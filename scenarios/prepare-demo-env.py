"""为新开发库创建 .env；不读写已有凭据。"""
import os
from pathlib import Path
import secrets

path = Path(__file__).resolve().parents[1] / '.env'
os.umask(0o077)
try:
    with path.open('x') as out:
        for name in ('MYSQL_PASSWORD', 'MYSQL_ROOT_PASSWORD', 'FULFILLMENT_DB_PASSWORD', 'OPERATION_DB_PASSWORD'):
            out.write(f'{name}={secrets.token_urlsafe(24)}\n')
except FileExistsError:
    raise SystemExit('保留已有 .env，未写入。')
print('已创建本地 .env；请与该项目的数据卷一起保管。')
