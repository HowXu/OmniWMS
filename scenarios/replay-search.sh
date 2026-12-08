#!/usr/bin/env bash
# Local Compose demo only. Adds a receipt and an order; retains both as evidence.
set -euo pipefail
cd "$(dirname "$0")/.."
dc() { docker compose --profile events --profile search "$@"; }
sql() { dc exec -T "$1" sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u "$MYSQL_USER" -NBr "$MYSQL_DATABASE"' <<< "$2"; }
http() { curl -fsS --max-time 15 "$@"; }
gateway=${WMS_GATEWAY_URL:-http://127.0.0.1:8080}
# Keep credentials out of curl arguments; emit only the token into the command substitution.
token=$(WMS_GATEWAY_URL="$gateway" python3 - <<'PY'
import json, os
from pathlib import Path
from urllib.request import Request, urlopen
file = Path(os.environ.get('WMS_AUTH_DIR', Path.home()/'.local/share/omniwms-dev/auth'))/'accounts.env'
pw = next(line.split('=', 1)[1] for line in file.read_text().splitlines() if line.startswith('WORKER_A_PASSWORD='))
req = Request(os.environ['WMS_GATEWAY_URL']+'/api/auth/login', data=json.dumps({'username':'worker-a','password':pw}).encode(), headers={'Content-Type':'application/json'})
with urlopen(req, timeout=10) as r: print(json.load(r)['accessToken'])
PY
)
authed() { printf 'Authorization: Bearer %s\n' "$token" | http -H @- "$@"; }
post() { authed -H 'Content-Type: application/json' -d "$2" "$gateway$1"; }
receipt_post() { printf '%s' "$2" | dc exec -T inventory curl -fsS -m 15 -H 'Content-Type: application/json' -d @- "http://localhost:8080$1"; }
field() { python3 -c 'import sys,json;print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }
# Poll by running a read-only check, never by submitting the action again.
until_true() { local i; for i in {1..120}; do if "$@"; then return 0; fi; sleep 1; done; echo "Timed out: $*" >&2; return 1; }
authed "$gateway/api/events?warehouseId=3" >/dev/null
[[ $(dc exec -T inventory printenv OUTBOX_ENABLED) == true ]]
[[ $(dc exec -T fulfillment printenv ORDER_EVENTS_ENABLED) == true ]]
barcode=$(sql mysql 'SELECT barcode FROM sku WHERE id=2'); [[ $barcode == D41-1796525326766 ]]
balance='SELECT on_hand,reserved FROM stock_balance WHERE warehouse_id=3 AND location_id=3 AND sku_id=2'
read -r original held <<< "$(sql mysql "$balance")"; [[ $original =~ ^[0-9]+$ && $held =~ ^[0-9]+$ ]]

tag="replay-search-$(date +%s%N)"; line='"warehouseId":3,"locationId":3,"skuId":2,"quantity":1'
restore() { dc start search >&2; }; trap restore EXIT
dc stop search; [[ -z $(dc ps --status running -q search) ]]
receipt=$(receipt_post /api/receipts "{\"receiptNo\":\"$tag\",$line}" | field id); receipt_post "/api/receipts/$receipt/post" '{}' >/dev/null
order=$(authed -H "Idempotency-Key: $tag" -H 'Content-Type: application/json' -d "{$line}" "$gateway/api/orders" | field id); [[ $order =~ ^[0-9]+$ ]]
state_is() { [[ $(authed "$gateway/api/orders/$order" | field status) == "$1" ]]; }; until_true state_is RESERVED
reservation=$(authed "$gateway/api/orders/$order" | field reservationId); [[ $reservation =~ ^[0-9]+$ ]]
ready() { task=$(sql operation-db "SELECT id FROM pick_task WHERE order_id=$order AND reservation_id=$reservation AND status='READY'"); [[ $task =~ ^[0-9]+$ ]]; }; until_true ready
claim=$(post "/api/tasks/$task/claim" "{\"operationId\":\"$tag-claim\"}" | field actionStatus); [[ $claim == CONFIRMED ]]; until_true state_is PICKING
scan=$(post "/api/tasks/$task/scan" "{\"operationId\":\"$tag-scan\",\"barcode\":\"$barcode\"}" | field actionStatus); [[ $scan == CONFIRMED ]]; until_true state_is SHIPPED
ship_count() { sql mysql "SELECT COUNT(*) FROM stock_movement WHERE source_type='SHIPMENT' AND source_id=$reservation AND delta_on_hand=-1 AND delta_reserved=-1"; }
[[ $(ship_count) == 1 && $(sql operation-db "SELECT status FROM pick_task WHERE id=$task") == DONE ]]; [[ $(sql mysql "$balance") == "$original"$'\t'"$held" ]]
post /api/assistant/ask "{\"orderId\":$order}" | python3 -c 'import sys,json;r=json.load(sys.stdin);assert r["reservation"]["status"]=="SHIPPED" and r["events"] is None'
[[ -z $(dc ps --status running -q search) ]]; idx='http://localhost:9200/wms-events-v1'; es() { dc exec -T elasticsearch curl -fsS --max-time 6 "$@"; }
count=$(es -H 'Content-Type: application/json' "$idx/_count" -d "{\"query\":{\"term\":{\"orderId\":\"$order\"}}}" | field count); [[ $count == 0 ]]
echo "search stopped: receipt=$receipt order=$order SHIPPED reservation=$reservation task=$task DONE movements=1 ES docs=$count"
restore; trap - EXIT
api="$gateway/api/events?warehouseId=3&orderId=$order"; timeline() { authed "$api" 2>/dev/null | python3 -c 'import json,sys;s=sys.stdin.read();t=json.loads(s) if s else {};sys.exit(0 if t.get("total")==3 and [e["eventType"] for e in t["events"]]==["ReservationCreated","PickingStarted","StockShipped"] else 1)'; }; until_true timeline
echo 'search restored: ReservationCreated -> PickingStarted -> StockShipped'
payload=$(sql mysql "SELECT payload FROM outbox_event WHERE order_id=$order AND sent_at IS NOT NULL AND payload->>'\$.eventType'='StockShipped'"); eid=$(field eventId <<< "$payload"); [[ $eid =~ ^[0-9a-f-]{36}$ ]]
version() { es "$idx/_doc/$eid" | field _version; }; before=$(version); printf '%s:%s\n' "$order" "$payload" | dc exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:9092 --topic wms.events.v1 --property parse.key=true --property key.separator=:
replayed() { after=$(version); (( after > before )); }; until_true replayed
es -XPOST "$idx/_refresh" >/dev/null; timeline; [[ $(ship_count) == 1 ]]; echo "replayed event=$eid ES version=$before->$after timeline docs=3 shipment movements=1"
