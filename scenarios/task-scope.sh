#!/usr/bin/env bash
# Local Compose acceptance: creates a warehouse-3 receipt/reservation and ships one unit.
# This slice exercises task writes; it does not place a fulfillment order.
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; source "${WMS_AUTH_DIR:-$HOME/.local/share/omniwms-dev/auth}/accounts.env"; set +a
python3 - <<'PY'
import json, os, subprocess as sp, time, urllib.request as u, urllib.error as err

dc=['docker','compose','--profile','events','exec','-T']
def sql(db,stmt):
    return sp.check_output(dc+[db,'sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -h127.0.0.1 -NB -u "$MYSQL_USER" "$MYSQL_DATABASE"'],input=stmt.encode()).decode().strip()
def inv(path,body):
    raw=sp.check_output(dc+['inventory','curl','-fsS','--max-time','12','-H','Content-Type: application/json','-d','@-','http://localhost:8080'+path],input=json.dumps(body).encode());return json.loads(raw) if raw else None
def post(path,body,status,token=None):
    h={'Content-Type':'application/json'}
    if token:h['Authorization']='Bearer '+token
    req=u.Request(os.environ.get('WMS_GATEWAY_URL', 'http://127.0.0.1:8080') + path,data=json.dumps(body).encode(),headers=h)
    try:r=u.urlopen(req,timeout=12)
    except err.HTTPError as e:r=e
    with r:
        assert r.status==status,(path,r.status,status)
        return json.load(r) if status==200 else None

def login(w):return post('/api/auth/login',{'username':'worker-'+w,'password':os.environ['WORKER_'+w.upper()+'_PASSWORD']},200)['accessToken']
a,b=login('a'),login('b');order=time.time_ns()//1_000_000;tag='task-scope-'+str(order)
line=dict(warehouseId=3,locationId=3,skuId=2,quantity=1);barcode=sql('mysql','SELECT barcode FROM sku WHERE id=2');assert barcode=='D41-1796525326766';balance='SELECT on_hand,reserved FROM stock_balance WHERE warehouse_id=3 AND location_id=3 AND sku_id=2';orig=sql('mysql',balance);assert orig
receipt=inv('/api/receipts',dict(line,receiptNo=tag))['id'];inv(f'/api/receipts/{receipt}/post',{});res=inv('/api/reservations',dict(line,orderId=order));assert res['status']=='RESERVED';rid=int(res['id'])
for i in range(55):
    t=sql('operation-db',f'SELECT id FROM pick_task WHERE reservation_id={rid} AND order_id={order}');
    if t:break
    time.sleep(1)
assert t,t;task=int(t);print(f'receipt={receipt}, inventory orderId={order}, reservation={rid}, task={task}',flush=True)
def task_state():return sql('operation-db',f'SELECT status,assignee FROM pick_task WHERE id={task}')
def actions():return sql('operation-db',f'SELECT action_type,actor,status FROM task_action WHERE task_id={task} ORDER BY action_type')
def stock_state():return sql('mysql',f'SELECT status FROM reservation WHERE id={rid}')
def shipped():return sql('mysql',f"SELECT COUNT(*) FROM stock_movement WHERE source_type='SHIPMENT' AND source_id={rid} AND delta_on_hand=-1 AND delta_reserved=-1")
def act(k,op,token,status):return post(f'/api/tasks/{task}/{k}',dict(operationId=tag+'-'+op,actor='not-the-signed-user',**({'barcode':barcode} if k=='scan' else {})),status,token)
for k in ['claim','scan']:
    act(k,'anonymous-'+k,None,401);act(k,'denied-'+k,b,403)
assert task_state()=='READY\tNULL' and not actions() and stock_state()=='RESERVED' and shipped()=='0';print('anonymous 401, wrong warehouse 403: READY, no assignee, zero actions, RESERVED, zero shipments')
for _ in range(2):assert act('claim','claim',a,200)['actionStatus']=='CONFIRMED'
assert task_state()=='PICKING\t1' and actions()=='CLAIM\t1\tCONFIRMED' and stock_state()=='PICKING';act('scan','denied-after-claim',b,403);assert actions()=='CLAIM\t1\tCONFIRMED' and shipped()=='0'
for _ in range(2):assert act('scan','scan',a,200)['actionStatus']=='CONFIRMED'
assert task_state()=='DONE\t1' and actions()=='CLAIM\t1\tCONFIRMED\nSCAN\t1\tCONFIRMED' and stock_state()=='SHIPPED' and shipped()=='1';assert sql('mysql',balance)==orig;print('authorized claim+scan (both replayed): DONE, actor=1, two CONFIRMED actions, SHIPPED, one -1/-1 movement, final balance='+orig.replace('\t','/'))
PY
