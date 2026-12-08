"""Local browser acceptance. Run with: uv run --with playwright python scenarios/ui-smoke.py ship
The ship phase adds one demo receipt and order. events ORDER_ID is read-only.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import time
from playwright.sync_api import sync_playwright, expect

parser = argparse.ArgumentParser()
parser.add_argument('phase', choices=['ship', 'events'])
parser.add_argument('order_id', type=int, nargs='?')
args = parser.parse_args()
if args.phase == 'events' and not args.order_id:
    parser.error('events needs the order ID printed by ship')
os.chdir(Path(__file__).resolve().parents[1])
auth = Path(os.environ.get('WMS_AUTH_DIR', Path.home()/'.local/share/omniwms-dev/auth'))/'accounts.env'
accounts = dict(line.split('=', 1) for line in auth.read_text().splitlines() if '=' in line)

def dc(service, cmd, data):
    return subprocess.check_output(['docker','compose','exec','-T',service,*cmd],input=data.encode()).decode().strip()
def sql(service, stmt):
    return dc(service,['sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u "$MYSQL_USER" "$MYSQL_DATABASE" -NB'],stmt)
def receipt():
    url='http://localhost:8080/api/receipts'
    def post(path, body):
        return dc('inventory',['curl','-fsS','--max-time','10','-H','Content-Type: application/json','-d','@-',url+path],json.dumps(body))
    r=json.loads(post('',dict(receiptNo='ui-'+str(time.time_ns()),warehouseId=3,locationId=3,skuId=2,quantity=1)))['id'];post(f'/{r}/post',{});return r

with sync_playwright() as pw:
    browser=pw.chromium.launch()
    try:
        page=browser.new_page(viewport={'width':1280,'height':840}); errors=[]
        page.on('pageerror',lambda e: errors.append(str(e)))
        page.goto(os.getenv('WMS_UI_URL','http://127.0.0.1:5173'),wait_until='networkidle')
        def login(w):
            page.locator('[name=username]').fill('worker-'+w);page.locator('[name=password]').fill(accounts['WORKER_'+w.upper()+'_PASSWORD']);page.get_by_role('button',name='登录',exact=True).click();expect(page.get_by_role('heading',name='库存台账')).to_be_visible()
        def nav(name):page.get_by_role('navigation').get_by_role('button',name=name).click()
        def query(label):page.get_by_role('button',name=label,exact=True).click()
        if args.phase=='ship':
            login('b');query('查询余额');expect(page.get_by_role('alert')).to_contain_text('无仓库权限');assert page.locator('[data-test=available]').count()==0
            query('退出');login('a');r=receipt();query('查询余额');expect(page.locator('[data-test=available]')).to_be_visible();assert int(page.locator('[data-test=available]').inner_text())>=1
            nav('订单工作台');query('提交订单');expect(page.locator('.record')).to_contain_text('RESERVED',timeout=15000);oid=int(page.locator('[name=orderId]').input_value())
            task=''
            for _ in range(60):
                task=sql('operation-db',f'SELECT id FROM pick_task WHERE order_id={oid}');
                if task:break
                time.sleep(1)
            assert task,'Kafka did not create a task'
            page.locator('[name=taskId]').fill(task);query('领取任务');expect(page.get_by_role('status').filter(has_text='领取已确认')).to_be_visible()
            page.locator('[name=barcode]').fill('D41-1796525326766');query('确认扫码');expect(page.get_by_role('status').filter(has_text='扫码已确认')).to_be_visible();expect(page.locator('[data-test=scan]')).to_be_disabled()
            for _ in range(35):
                query('刷新订单');page.wait_for_selector('.record');
                if 'SHIPPED' in page.locator('.record').inner_text():break
                time.sleep(1)
            expect(page.locator('.record')).to_contain_text('SHIPPED');assert sql('mysql',f"SELECT COUNT(*) FROM stock_movement m JOIN reservation r ON m.source_id=r.id WHERE r.order_id={oid} AND m.source_type='SHIPMENT' AND m.delta_on_hand=-1 AND m.delta_reserved=-1")=='1'
            print(f'B: stock 403 (no quantity); A: receipt={r}, browser order={oid}, task={task}, SHIPPED, one shipment')
        else:
            login('a');nav('事件时间线');page.locator('[name=orderId]').fill(str(args.order_id));query('查询事件');expect(page.locator('.timeline li')).to_have_count(3,timeout=15000);assert page.locator('.timeline code').all_text_contents()==['ReservationCreated','PickingStarted','StockShipped'];print('events through browser: ReservationCreated -> PickingStarted -> StockShipped')
            page.set_viewport_size({'width':390,'height':844});assert page.evaluate('document.documentElement.scrollWidth <= innerWidth');expect(page.get_by_role('button',name='查询事件')).to_be_visible()
        assert not errors,errors
    finally:browser.close()
