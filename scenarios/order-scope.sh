#!/usr/bin/env bash
# Read-only D5.1 check. Uses the retained warehouse-3 order from replay-search.sh.
set -euo pipefail
set -a; source "${WMS_AUTH_DIR:-$HOME/.local/share/omniwms-dev/auth}/accounts.env"; set +a
python3 - <<'PY'
import json, os, urllib.request as u, urllib.error as err
base=os.getenv('WMS_GATEWAY_URL','http://127.0.0.1:8080'); oid=int(os.getenv('WMS_SHIPPED_ORDER_ID','2'))
def call(host,path,code,token=None,body=None):
    headers={'Content-Type':'application/json'} if body is not None else {}
    if token: headers['Authorization']='Bearer '+token
    req=u.Request(host+path,data=json.dumps(body).encode() if body is not None else None,headers=headers)
    try: res=u.urlopen(req,timeout=8)
    except err.HTTPError as e: res=e
    with res:
        assert res.status==code,(path,res.status,code)
        return json.load(res) if code==200 else None

def login(worker):
    return call(base,'/api/auth/login',200,body={'username':'worker-'+worker,'password':os.environ['WORKER_'+worker.upper()+'_PASSWORD']})['accessToken']
a,b=login('a'),login('b')
for label,host in [('Gateway',base),('Fulfillment',os.getenv('WMS_DIRECT_FULFILLMENT_URL'))]:
    if not host: continue
    path=f'/api/orders/{oid}'; call(host,path,401);call(host,path,403,b);call(host,path+'?warehouseId=2',403,b)
    order=call(host,path,200,a);assert (order['id'],order['warehouseId'],order['status'])==(oid,3,'SHIPPED')
    call(host,'/api/orders/9223372036854775807',404,a)
    print(f'{label}: anonymous 401; worker-b 403 (also with warehouseId=2); worker-a 200 order {oid}, warehouse 3, SHIPPED; missing order 404')
PY
