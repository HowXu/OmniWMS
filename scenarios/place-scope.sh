#!/usr/bin/env bash
# Development Compose only: posts a one-unit receipt and ships it through the gateway.
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; source "${WMS_AUTH_DIR:-$HOME/.local/share/omniwms-dev/auth}/accounts.env"; set +a
python3 - <<'PY'
import json, os, subprocess as sp, time, urllib.request as u, urllib.error as err

dc=['docker','compose','--profile','events','exec','-T']
def sql(db,q):
    return sp.check_output(dc+[db,'sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u "$MYSQL_USER" "$MYSQL_DATABASE" -NB'],input=q.encode()).decode().strip()
def call(path, codes, body=None, token=None, key=None):
    h={'Content-Type':'application/json'} if body is not None else {}
    if token: h['Authorization']='Bearer '+token
    if key: h['Idempotency-Key']=key
    req=u.Request(os.environ.get('WMS_GATEWAY_URL', 'http://127.0.0.1:8080') + path,data=json.dumps(body).encode() if body is not None else None,headers=h)
    try:r=u.urlopen(req,timeout=15)
    except err.HTTPError as e:r=e
    with r:
        assert r.status in codes,(req.get_method(),path,r.status,codes)
        return json.load(r) if r.status in (200,202) else None

def inv(path,body):
    raw=sp.check_output(dc+['inventory','curl','-fsS','--max-time','12','-H','Content-Type: application/json','-d','@-','http://localhost:8080'+path],input=json.dumps(body).encode()); return json.loads(raw) if raw else None

def wait(check):
    for i in range(60):
        val=check()
        if val:return val
        time.sleep(1)
    raise RuntimeError('timed out: '+check.__name__)
def login(w):return call('/api/auth/login',[200],{'username':'worker-'+w,'password':os.environ['WORKER_'+w.upper()+'_PASSWORD']})['accessToken']
a,b=login('a'),login('b');tag='place-scope-'+str(time.time_ns());path='/api/orders';line=dict(warehouseId=3,locationId=3,skuId=2,quantity=1)
barcode=sql('mysql','SELECT barcode FROM sku WHERE id=2');assert barcode=='D41-1796525326766';bal='SELECT on_hand,reserved FROM stock_balance WHERE warehouse_id=3 AND location_id=3 AND sku_id=2';start=sql('mysql',bal);assert start

def counts():return (sql('orders-db','SELECT COUNT(*) FROM outbound_order;SELECT COUNT(*) FROM outbound_order_line'),sql('mysql','SELECT COUNT(*) FROM reservation'))
before=counts();call(path,[401],line,None,tag);call(path,[403],line,b,tag);assert counts()==before;print('anonymous 401; worker-b 403; order, line and reservation counts unchanged',flush=True)
receipt=inv('/api/receipts',dict(line,receiptNo=tag))['id'];inv(f'/api/receipts/{receipt}/post',{});placed=call(path,[200,202],line,a,tag);oid=int(placed['id']);detail=path+'/'+str(oid)
def state(want):
    def read():
        o=call(detail,[200],token=a);return o if o['status']==want else None
    return wait(read)
reserved=state('RESERVED');rid=int(reserved['reservationId']);again=call(path,[200],line,a,tag);assert again==reserved;call(path,[409],dict(line,quantity=2),a,tag);call(path,[403],line,b,tag);assert sql('orders-db',f"SELECT COUNT(*) FROM outbound_order WHERE warehouse_id=3 AND request_key='{tag}';SELECT COUNT(*) FROM outbound_order_line WHERE order_id={oid}")=='1\n1';assert sql('mysql',f'SELECT COUNT(*) FROM reservation WHERE order_id={oid}')=='1';print(f'receipt={receipt}, order={oid}, reservation={rid}: same-key replay returned same order; changed quantity 409; cross-warehouse replay 403',flush=True)
task=int(wait(lambda:sql('operation-db',f'SELECT id FROM pick_task WHERE reservation_id={rid} AND order_id={oid}')))
for kind,want in [('claim','PICKING'),('scan','SHIPPED')]:
    body={'operationId':tag+'-'+kind};body.update({'barcode':barcode} if kind=='scan' else {});r=call(f'/api/tasks/{task}/{kind}',[200,202],body,a);assert r['orderId']==oid and r['reservationId']==rid;state(want)
assert sql('operation-db',f'SELECT status,assignee FROM pick_task WHERE id={task}')=='DONE\t1';assert sql('operation-db',f"SELECT COUNT(*) FROM task_action WHERE task_id={task} AND actor='1' AND status='CONFIRMED'")=='2';assert sql('mysql',f"SELECT status FROM reservation WHERE id={rid};SELECT COUNT(*) FROM stock_movement WHERE source_type='SHIPMENT' AND source_id={rid} AND delta_on_hand=-1 AND delta_reserved=-1")=='SHIPPED\n1';assert sql('mysql',bal)==start;print(f'GET order {oid}: RESERVED -> PICKING -> SHIPPED; task={task} DONE, assignee=1; one shipment movement, final on_hand/reserved={start.replace(chr(9),"/")}')
PY
