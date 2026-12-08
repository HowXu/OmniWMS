"""追加本机演示数据。重复运行不补回已消耗库存，不重置任务。"""
import json
import os
import subprocess
import time
from pathlib import Path
from urllib.request import Request, urlopen

os.chdir(Path(__file__).resolve().parents[1])
accounts = dict(line.split('=', 1) for line in (Path(os.environ.get('WMS_AUTH_DIR', Path.home()/'.local/share/omniwms-dev/auth'))/'accounts.env').read_text().splitlines() if '=' in line)

def dc(service, args, data=''):
    return subprocess.check_output(['docker','compose','exec','-T',service,*args],input=data.encode()).decode().strip()

def sql(service, stmt):
    return dc(service,['sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --default-character-set=utf8mb4 -NB -u "$MYSQL_USER" "$MYSQL_DATABASE"'],stmt)

def api(path, token=None, body=None, key=None):
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    if key: headers['Idempotency-Key']=key
    with urlopen(Request(os.environ.get('WMS_GATEWAY_URL', 'http://127.0.0.1:8080') + path,data=json.dumps(body).encode() if body is not None else None,headers=headers),timeout=15) as res:
        return json.load(res)

def inv_post(path,body):
    raw=dc('inventory',['curl','-fsS','--max-time','12','-H','Content-Type: application/json','-d','@-','http://localhost:8080'+path],json.dumps(body));return json.loads(raw) if raw else None

def wait(fn):
    for _ in range(60):
        value=fn()
        if value:return value
        time.sleep(1)
    raise RuntimeError('等待业务结果超时；可用同一脚本重试')

# These ids are used by the Vue examples, demo accounts and existing D4 scenarios.
# Fail rather than overwriting an unrelated catalog entry with the same id.
def catalog(table, columns, values, where):
    sql('mysql',f'INSERT INTO {table} ({columns}) SELECT {values} WHERE NOT EXISTS (SELECT 1 FROM {table} WHERE {where});')
    return int(sql('mysql',f'SELECT id FROM {table} WHERE {where}'))

if __name__ == '__main__':
    tokens={w:api('/api/auth/login',body={'username':'worker-'+u,'password':accounts['WORKER_'+u.upper()+'_PASSWORD']})['accessToken'] for w,u in [(3,'a'),(2,'b')]}
    assert dc('inventory',['printenv','OUTBOX_ENABLED'])=='true' and dc('fulfillment',['printenv','ORDER_EVENTS_ENABLED'])=='true'
    for columns,values,where in [('id,code,name',"3,'D41-1796525326766','D4.1 演示仓'","id=3 AND code='D41-1796525326766'"),('id,code,name',"2,'SAMPLE-B','城南前置仓'","id=2 AND code='SAMPLE-B'")]:
        catalog('warehouse',columns,values,where)
    for wh,code in [(3,'DEMO'),(2,'B-01')]:
        catalog('warehouse_location','id,warehouse_id,code',f"{wh},{wh},'{code}'",f"id={wh} AND warehouse_id={wh} AND code='{code}'")
    demo=catalog('sku','id,code,barcode,name,unit',"2,'D41-1796525326766','D41-1796525326766','D4.1 演示商品','件'","id=2 AND code='D41-1796525326766' AND barcode='D41-1796525326766'")
    bag=catalog('sku','code,barcode,name,unit',"'SAMPLE-BAG','WMS-BAG-01','保温配送袋','个'","code='SAMPLE-BAG' AND barcode='WMS-BAG-01'")
    label=catalog('sku','code,barcode,name,unit',"'SAMPLE-LABEL','WMS-LABEL-01','热敏标签纸','卷'","code='SAMPLE-LABEL' AND barcode='WMS-LABEL-01'")
    stocks=[(3,demo,60),(3,bag,32),(3,label,18),(2,bag,24),(2,label,40)]
    def line(w,s,n): return dict(warehouseId=w,locationId=w,skuId=s,quantity=n)
    for w,s,n in stocks:
        key=f'SAMPLE-V1-IN-{w}-{s}';rid=sql('mysql',f"SELECT id FROM receipt WHERE warehouse_id={w} AND receipt_no='{key}'")
        if not rid: rid=inv_post('/api/receipts',dict(line(w,s,n),receiptNo=key))['id']
        assert sql('mysql',f'SELECT location_id,sku_id,quantity FROM receipt_line WHERE receipt_id={int(rid)}')==f'{w}\t{s}\t{n}'
        inv_post(f'/api/receipts/{rid}/post',{})
    for w,s,n,name,stage,barcode in [(3,demo,3,'A-SENT','SHIPPED','D41-1796525326766'),(3,demo,4,'A-PICK','PICKING','D41-1796525326766'),(2,label,5,'B-SENT','SHIPPED','WMS-LABEL-01'),(2,bag,2,'B-READY','RESERVED','WMS-BAG-01')]:
        key='SAMPLE-V1-'+name; token=tokens[w]; existing=sql('orders-db',f"SELECT id FROM outbound_order WHERE warehouse_id={w} AND request_key='{key}'")
        oid=int(existing) if existing else api('/api/orders',token,line(w,s,n),key)['id']
        def read_order():return api(f'/api/orders/{oid}',token)
        order=wait(lambda:(row if (row:=read_order())['status']!='PENDING' else None));assert (order['warehouseId'],order['skuId'],order['quantity'])==(w,s,n)
        if order['status']=='INSUFFICIENT':raise RuntimeError(f'订单 {oid} 库存不足，保留原结果')
        task=int(wait(lambda:sql('operation-db',f'SELECT id FROM pick_task WHERE order_id={oid} AND reservation_id={int(order["reservationId"])}')))
        for action,old,new in [('claim','RESERVED','PICKING'),('scan','PICKING','SHIPPED')]:
            if stage=='RESERVED' or (action=='scan' and stage!='SHIPPED') or read_order()['status']!=old:continue
            body={'operationId':key+'-'+action};body.update({'barcode':barcode} if action=='scan' else {})
            api(f'/api/tasks/{task}/{action}',token,body);wait(lambda:read_order()['status']==new)
        status=read_order()['status']; needed={'RESERVED':1,'PICKING':2,'SHIPPED':3,'EXPIRED':2}[status]
        wait(lambda:api(f'/api/events?warehouseId={w}&orderId={oid}',token)['total']>=needed)
        print(f'{name}: warehouse={w} order={oid} task={task} status={status} barcode={barcode}',flush=True)
    for w,s,_ in stocks:
        print(f'{w}/{w}/{s}:',api(f'/api/stock?warehouseId={w}&locationId={w}&skuId={s}',tokens[w]))
