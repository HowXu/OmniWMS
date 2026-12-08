#!/usr/bin/env bash
# Local demo only. Passwords and tokens are never printed.
set -euo pipefail
set -a; source "${WMS_AUTH_DIR:-$HOME/.local/share/omniwms-dev/auth}/accounts.env"; set +a
python3 - <<'PY'
import json, os, urllib.request as u, urllib.error as err
base=os.getenv('WMS_GATEWAY_URL','http://127.0.0.1:8080'); oid=int(os.getenv('WMS_SHIPPED_ORDER_ID','2')); event=f'/api/events?warehouseId=3&orderId={oid}'
def call(path, expected, *, data=None, token=None, headers=None, host=base):
    h=dict(headers or {}); body=None
    if data is not None: h['Content-Type']='application/json'; body=json.dumps(data).encode()
    if token is not None: h['Authorization']='Bearer '+token
    r=u.Request(host+path,headers=h,data=body)
    try: res=u.urlopen(r,timeout=8)
    except err.HTTPError as e: res=e
    with res:
        assert res.status==expected,(r.method if hasattr(r,'method') else r.get_method(),path,res.status,expected)
        return json.load(res) if res.status==200 else None
call(event,401); call(event,401,headers={'X-User-Id':'1','X-Warehouse-Id':'3'}); print('401 anonymous, including self-declared identity')
call('/api/auth/login',401,data={'username':'worker-a','password':'wrong'}); print('401 wrong password')
def login(name,var):
    v=call('/api/auth/login',200,data={'username':name,'password':os.environ[var]}); assert v['expiresIn']==900; return v['accessToken']
a=login('worker-a','WORKER_A_PASSWORD'); b=login('worker-b','WORKER_B_PASSWORD'); call(event,403,token=b,headers={'X-Warehouse-Id':'3'});print('403 worker-b reads warehouse 3')
t=call(event,200,token=a); assert t['total']==3 and [e['eventType'] for e in t['events']]==['ReservationCreated','PickingStarted','StockShipped']; print(f'200 worker-a reads warehouse 3, order {oid}: three events');call('/api/events?warehouseId=2',200,token=b)
if 'WMS_DIRECT_SEARCH_URL' in os.environ:
    direct=os.environ['WMS_DIRECT_SEARCH_URL'];call(event,401,host=direct);call(event,403,token=b,host=direct);print('direct search also rejects missing token / wrong warehouse')
PY
