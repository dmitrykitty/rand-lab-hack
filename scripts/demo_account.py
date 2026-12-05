"""Create (or remove) a portal account for a demo in a running Compose project.

The password is random and printed once; only its PBKDF2 hash (the format the backend checks) is stored.
An existing account is left alone unless --reset is given.

    python3 scripts/demo_account.py                         # login "demo", role admin, sees all clients
    python3 scripts/demo_account.py --login jury --role pracownik --scope uczestnicy
    python3 scripts/demo_account.py --login jury --delete
"""

import argparse
import base64
import hashlib
import secrets
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ROLES = ("admin", "kierownik", "pracownik")
ITERATIONS = 100_000


def password_hash(password: str) -> str:
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, ITERATIONS, 32)
    return "$".join(("pbkdf2-sha256", str(ITERATIONS), base64.b64encode(salt).decode(), base64.b64encode(digest).decode()))


def psql(project: str, sql: str, **variables: str) -> str:
    """Values go in as psql variables (:'name'), so a login or scope cannot break the SQL."""
    command = ["docker", "compose", "-p", project, "exec", "-T", "postgres",
               "psql", "-q", "-At", "-U", "crm", "-d", "crm", "-v", "ON_ERROR_STOP=1"]
    for name, value in variables.items():
        command += ["-v", f"{name}={value}"]
    result = subprocess.run(command, input=sql, text=True, capture_output=True, cwd=ROOT)
    if result.returncode:
        sys.exit(f"psql failed: {result.stderr.strip()}")
    return result.stdout.strip()


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--project", default="eppka", help="Compose project (default: eppka)")
    parser.add_argument("--login", default="demo")
    parser.add_argument("--name", help="display name (default: 'Demo <login>')")
    parser.add_argument("--role", choices=ROLES, default="admin")
    parser.add_argument("--scope", help="limit the account to clients of this scope, e.g. uczestnicy")
    parser.add_argument("--reset", action="store_true", help="overwrite an existing account with a new password")
    parser.add_argument("--delete", action="store_true", help="remove the account instead")
    args = parser.parse_args()

    if args.delete:
        removed = psql(args.project, "DELETE FROM konta WHERE login = :'login' RETURNING login;\n", login=args.login)
        print(f"Removed {args.login}." if removed else f"No account {args.login}.")
        return

    exists = psql(args.project, "SELECT 1 FROM konta WHERE login = :'login';\n", login=args.login)
    if exists and not args.reset:
        sys.exit(f"Account {args.login} already exists. Use --reset to set a new password, or another --login.")

    password = secrets.token_urlsafe(12)
    scope = "NULL" if args.scope is None else ":'scope'"
    variables = {"login": args.login, "name": args.name or f"Demo {args.login}", "role": args.role,
                 "hash": password_hash(password)}
    if args.scope is not None:
        variables["scope"] = args.scope
    psql(args.project, f"""
        INSERT INTO konta (login, nazwa, rola, zakres, skrot_hasla)
        VALUES (:'login', :'name', :'role', {scope}, :'hash')
        ON CONFLICT (login) DO UPDATE SET nazwa = EXCLUDED.nazwa, rola = EXCLUDED.rola,
            zakres = EXCLUDED.zakres, skrot_hasla = EXCLUDED.skrot_hasla;
        """, **variables)
    print(f"Login: {args.login}\nPassword: {password}\nRole: {args.role}, scope: {args.scope or 'all clients'}")
    print(f"Remove after the demo: python3 scripts/demo_account.py --project {args.project} --login {args.login} --delete")


if __name__ == "__main__":
    main()
