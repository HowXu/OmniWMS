# Run: uv run --no-project --with bcrypt python scenarios/prepare-auth.py
"""Provision local demo credentials outside the repository, once per auth DB volume."""
import os
from pathlib import Path
import secrets
import subprocess
import bcrypt

base = Path(os.environ.get('WMS_AUTH_DIR', Path.home() / '.local/share/omniwms-dev/auth'))
os.umask(0o077)
base.parent.mkdir(parents=True, exist_ok=True)
if base.exists():
    raise SystemExit(f'{base} already exists; keeping keys and passwords unchanged')
base.mkdir()
subprocess.run(['openssl', 'genpkey', '-algorithm', 'RSA', '-pkeyopt', 'rsa_keygen_bits:3072',
                '-out', str(base / 'private.pem')], check=True, stderr=subprocess.DEVNULL)
a, b, db = (secrets.token_urlsafe(24) for _ in range(3))
def hashed(p):
    return bcrypt.hashpw(p.encode(), bcrypt.gensalt(rounds=10, prefix=b'2b')).decode()
(base / 'db.env').write_text(f'MYSQL_PASSWORD={db}\n')
# Single quotes prevent Docker Compose from expanding the dollar signs in BCrypt hashes.
(base / 'gateway.env').write_text(f"SPRING_DATASOURCE_PASSWORD={db}\nWMS_HASH_A='{hashed(a)}'\nWMS_HASH_B='{hashed(b)}'\n")
(base / 'accounts.env').write_text(f'WORKER_A_PASSWORD={a}\nWORKER_B_PASSWORD={b}\n')
print(f'Created local development keys and credentials in {base}; do not commit or regenerate for an existing auth database.')
