"""Contract test of the /api protocol: replays one scripted session against a running backend.

The expected answers were recorded once from the original Python backend (the behaviour the unchanged
frontend was built against) and frozen in `reference.json`. Only status, inner `kod` and a SHA-256 of each
answer are stored, so the file contains no customer data from the recovered database.

The stack must start from a freshly imported database (`odzyskane/import.sql`), because the scenario
creates, changes and deletes records and the generated ids are part of the answers.

Usage (from the repository root, with the migration venv active):
    python -m tests.contract.check_contract --url http://127.0.0.1:8083 --project eppka-java
    python -m tests.contract.check_contract --url ... --project ... --record   # re-freeze the reference

Test accounts are created in the database with a random password generated for this run only.
"""

import argparse
import base64
import hashlib
import json
import re
import secrets
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path
from http.cookiejar import CookieJar
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import HTTPCookieProcessor, Request, build_opener

from migracja.krypto import ROOT, haslo_skrot, klucz_usb, ramka_odszyfruj, ramka_zaszyfruj

USB_KEY = klucz_usb(ROOT / "materialy/klucz-usb/klucz.bin")
REFERENCE = Path(__file__).with_name("reference.json")

# login -> (role, scope)
TEST_ACCOUNTS = {
    "t-admin": ("admin", None),
    "t-admin-z": ("admin", "uczestnicy"),
    "t-kier": ("kierownik", None),
    "t-prac": ("pracownik", "uczestnicy"),
}


@dataclass
class Exchange:
    step: str
    status: int
    body: object


@dataclass
class Backend:
    url: str
    project: str
    transcript: list[Exchange] = field(default_factory=list)
    sessions: dict = field(default_factory=dict)

    def client(self, account: str | None):
        if account not in self.sessions:
            self.sessions[account] = build_opener(HTTPCookieProcessor(CookieJar()))
        return self.sessions[account]

    def raw(self, step: str, path: str, *, account=None, data: bytes | None = None, headers=None, method=None):
        request = Request(self.url + path, data=data, headers=headers or {}, method=method)
        try:
            with self.client(account).open(request, timeout=180) as response:
                status, payload = response.status, response.read()
        except HTTPError as error:
            status, payload = error.code, error.read()
        return status, payload

    def api(self, step: str, account: str | None, operation: str | None, **params):
        message = dict(params)
        if operation is not None:
            message["op"] = operation
        frame = ramka_zaszyfruj(USB_KEY, json.dumps(message, ensure_ascii=False).encode())
        status, payload = self.raw(step, "/api", account=account, data=frame.encode(),
                                   headers={"Content-Type": "application/json", "X-CRM": "1"})
        if status == 200:
            body = json.loads(ramka_odszyfruj(USB_KEY, json.loads(payload)))
        else:
            body = payload.decode("utf-8", "replace")
        self.transcript.append(Exchange(step, status, body))
        return body if isinstance(body, dict) else {}

    def record_raw(self, step: str, path: str, **kwargs):
        status, payload = self.raw(step, path, **kwargs)
        self.transcript.append(Exchange(step, status, payload.decode("utf-8", "replace")))

    def rag(self, step: str, account: str | None, question: str | None):
        if question is None:
            status, payload = self.raw(step, "/rag", account=account)
        else:
            status, payload = self.raw(step, "/rag", account=account, data=urlencode({"pytanie": question}).encode(),
                                       headers={"Content-Type": "application/x-www-form-urlencoded"})
        html = payload.decode("utf-8", "replace")
        sources = re.findall(r"\(klient (\d+), znak (\d+)\)", html)
        alert = re.search(r'<p role="alert">(.*?)</p>', html, re.S)
        self.transcript.append(Exchange(step, status, {"sources": sources, "alert": alert.group(1) if alert else None}))


def create_test_accounts(project: str, password: str) -> None:
    rows = []
    for login, (role, scope) in TEST_ACCOUNTS.items():
        scope_sql = "NULL" if scope is None else f"'{scope}'"
        rows.append(f"('{login}', 'Test {login}', '{role}', {scope_sql}, '{haslo_skrot(password)}')")
    sql = ("INSERT INTO konta (login, nazwa, rola, zakres, skrot_hasla) VALUES " + ", ".join(rows) +
           " ON CONFLICT (login) DO UPDATE SET nazwa = EXCLUDED.nazwa, rola = EXCLUDED.rola, "
           "zakres = EXCLUDED.zakres, skrot_hasla = EXCLUDED.skrot_hasla;")
    subprocess.run(["docker", "compose", "-p", project, "exec", "-T", "postgres", "psql", "-q", "-U", "crm", "-d", "crm",
                    "-v", "ON_ERROR_STOP=1", "-c", sql], check=True, cwd=ROOT)


def scenario(b: Backend, password: str) -> None:
    # --- transport level (/zdrowie is not proxied by nginx, so it is not part of the contract) ---
    b.record_raw("api GET", "/api", headers={"X-CRM": "1"})
    b.record_raw("api without X-CRM", "/api", data=b"{}", headers={"Content-Type": "application/json"})
    b.record_raw("api garbage frame", "/api", data=b"not json", headers={"X-CRM": "1"})
    b.record_raw("api wrong key frame", "/api", headers={"X-CRM": "1"},
                 data=ramka_zaszyfruj(bytes(32), b'{"op":"ja"}').encode())
    b.record_raw("api frame not an object", "/api", headers={"X-CRM": "1"},
                 data=ramka_zaszyfruj(USB_KEY, b'[1,2]').encode())

    # --- anonymous ---------------------------------------------------------------------------
    b.api("anon ja", None, "ja")
    b.api("anon lista", None, "lista", typ="klienci")
    b.api("anon no op", None, None)
    b.api("login wrong password", None, "logowanie", login="t-admin", haslo="wrong-password")
    b.api("login unknown", None, "logowanie", login="nobody-here", haslo=password)
    b.api("login empty", None, "logowanie", login="", haslo=password)
    b.api("login non-string", None, "logowanie", login=123, haslo=password)
    b.api("login too long", None, "logowanie", login="x" * 31, haslo=password)

    # --- sessions ----------------------------------------------------------------------------
    for login in TEST_ACCOUNTS:
        b.api(f"login {login}", login, "logowanie", login=f"  {login} ", haslo=password)
        b.api(f"ja {login}", login, "ja")
    b.api("unknown op", "t-admin", "nieznana")
    b.api("op not a string", "t-admin", None, op=5)

    # --- reading -----------------------------------------------------------------------------
    for record_type in ("klienci", "kontakty", "sprawy", "szanse", "zamowienia", "zalaczniki"):
        b.api(f"lista {record_type}", "t-admin", "lista", typ=record_type)
        b.api(f"lista {record_type} scoped", "t-admin-z", "lista", typ=record_type)
    b.api("lista kontakty of client 5", "t-admin", "lista", typ="kontakty", klientId=5)
    b.api("lista klienci ignores klientId", "t-admin", "lista", typ="klienci", klientId=5)
    b.api("lista unknown type", "t-admin", "lista", typ="nieznany")
    b.api("lista missing type", "t-admin", "lista")
    b.api("jeden klient 1", "t-admin", "jeden", typ="klienci", id=1)
    b.api("jeden szansa 3", "t-admin", "jeden", typ="szanse", id=3)
    b.api("jeden zamowienie 7", "t-admin", "jeden", typ="zamowienia", id=7)
    b.api("jeden no id", "t-admin", "jeden", typ="klienci")
    b.api("jeden id as string", "t-admin", "jeden", typ="klienci", id="1")
    b.api("jeden id as float", "t-admin", "jeden", typ="klienci", id=1.0)
    b.api("jeden id as bool", "t-admin", "jeden", typ="klienci", id=True)
    b.api("jeden id too big", "t-admin", "jeden", typ="klienci", id=2**31)
    b.api("jeden missing", "t-admin", "jeden", typ="klienci", id=999999)
    b.api("jeden zalacznik", "t-admin", "jeden", typ="zalaczniki", id=1)
    b.api("jeden unknown type", "t-admin", "jeden", typ="nieznany", id=1)
    b.api("jeden out of scope", "t-admin-z", "jeden", typ="klienci", id=1)
    b.api("jeden in scope", "t-admin-z", "jeden", typ="klienci", id=601)

    # --- attachments: download ---------------------------------------------------------------
    attachments = b.api("lista zalaczniki for download", "t-admin", "lista", typ="zalaczniki").get("dane") or []
    for index in range(12):  # fixed number of steps, so both transcripts stay aligned even if one side fails
        record = attachments[index] if index < len(attachments) else {"id": -1, "klientId": -1}
        b.api(f"pobierz #{index}", "t-admin", "zalacznikPobierz", id=record["id"], klientId=record["klientId"])
    first = attachments[0] if attachments else {"id": -1, "klientId": -1}
    b.api("pobierz wrong client", "t-admin", "zalacznikPobierz", id=first["id"], klientId=first["klientId"] + 1)
    b.api("pobierz out of scope", "t-admin-z", "zalacznikPobierz", id=first["id"], klientId=first["klientId"])
    b.api("pobierz no ids", "t-admin", "zalacznikPobierz")

    # --- creating and changing records ------------------------------------------------------
    client = {"nazwa": "  Kontrakt Test Sp. z o.o. ", "nip": "1234567890", "email": "a@b.pl", "telefon": "123",
              "miasto": "Łódź", "adres": "ul. Testowa 1", "status": "Aktywny", "regulamin": "Regulamin testowy.",
              "rodzaj": "Firma"}
    created = b.api("dodaj klient", "t-admin", "dodaj", typ="klienci", dane=client)
    client_id = (created.get("dane") or {}).get("id")
    b.api("jeden new klient", "t-admin", "jeden", typ="klienci", id=client_id)
    b.api("dodaj klient no name", "t-admin", "dodaj", typ="klienci", dane={**client, "nazwa": "  "})
    b.api("dodaj klient bad status", "t-admin", "dodaj", typ="klienci", dane={**client, "status": "Zły"})
    b.api("dodaj klient long nip", "t-admin", "dodaj", typ="klienci", dane={**client, "nip": "1" * 21})
    b.api("dodaj klient nul char", "t-admin", "dodaj", typ="klienci", dane={**client, "miasto": "a\0b"})
    b.api("dodaj klient dane not object", "t-admin", "dodaj", typ="klienci", dane="x")
    b.api("dodaj klient non-string field", "t-admin", "dodaj", typ="klienci", dane={**client, "nip": 123})
    b.api("zmien klient", "t-admin", "zmien", typ="klienci", id=client_id, dane={**client, "miasto": "Gdańsk"})
    b.api("jeden changed klient", "t-admin", "jeden", typ="klienci", id=client_id)
    b.api("zmien missing klient", "t-admin", "zmien", typ="klienci", id=999999, dane=client)
    b.api("zmien no id", "t-admin", "zmien", typ="klienci", dane=client)

    contact = {"data": "2026-12-05", "rodzaj": "Telefon", "temat": "Test", "tresc": "Treść"}
    contact_id = (b.api("dodaj kontakt", "t-admin", "dodaj", typ="kontakty", dane=contact, klientId=client_id)
                  .get("dane") or {}).get("id")
    b.api("dodaj kontakt no client", "t-admin", "dodaj", typ="kontakty", dane=contact)
    b.api("dodaj kontakt missing client", "t-admin", "dodaj", typ="kontakty", dane=contact, klientId=999999)
    b.api("dodaj kontakt bad date", "t-admin", "dodaj", typ="kontakty", dane={**contact, "data": "2026-13-01"},
          klientId=client_id)
    b.api("dodaj kontakt compact date", "t-admin", "dodaj", typ="kontakty", dane={**contact, "data": "20261205"},
          klientId=client_id)
    b.api("dodaj kontakt year zero", "t-admin", "dodaj", typ="kontakty", dane={**contact, "data": "0000-01-01"},
          klientId=client_id)
    b.api("dodaj kontakt out of scope", "t-admin-z", "dodaj", typ="kontakty", dane=contact, klientId=1)

    case = {"tytul": "Sprawa", "opis": "", "status": "Nowa", "priorytet": "Wysoki", "termin": ""}
    case_id = (b.api("dodaj sprawa", "t-admin", "dodaj", typ="sprawy", dane=case, klientId=client_id)
               .get("dane") or {}).get("id")
    b.api("jeden sprawa empty date", "t-admin", "jeden", typ="sprawy", id=case_id)

    deal = {"nazwa": "Szansa", "etap": "Oferta", "wartosc": "12.5", "dataZamkniecia": "2027-01-31"}
    deal_id = (b.api("dodaj szansa", "t-admin", "dodaj", typ="szanse", dane=deal, klientId=client_id)
               .get("dane") or {}).get("id")
    b.api("jeden szansa amount", "t-admin", "jeden", typ="szanse", id=deal_id)
    for amount in ("abc", "1000000000", "-5", "1,5", ".5", "7.", "1.239"):
        b.api(f"szansa amount {amount}", "t-admin", "dodaj", typ="szanse", dane={**deal, "wartosc": amount},
              klientId=client_id)
    b.api("zmien szansa moves client", "t-admin", "zmien", typ="szanse", id=deal_id, dane=deal, klientId=2)
    b.api("jeden moved szansa", "t-admin", "jeden", typ="szanse", id=deal_id)

    order = {"numer": "ZAM/1", "data": "2026-12-01", "pozycje": "1x test", "wartosc": "99.99", "status": "Nowe"}
    b.api("dodaj zamowienie", "t-admin", "dodaj", typ="zamowienia", dane=order, klientId=client_id)
    b.api("dodaj zalacznik via dodaj", "t-admin", "dodaj", typ="zalaczniki", dane={}, klientId=client_id)

    # --- scoped writes ------------------------------------------------------------------------
    scoped = b.api("scoped dodaj klient", "t-admin-z", "dodaj", typ="klienci", dane={**client, "nazwa": "Zakresowy"})
    scoped_id = (scoped.get("dane") or {}).get("id")
    b.api("scoped sees new klient", "t-admin-z", "jeden", typ="klienci", id=scoped_id)
    b.api("scoped lista after add", "t-prac", "lista", typ="klienci")
    b.api("scoped zmien out of scope", "t-admin-z", "zmien", typ="klienci", id=1, dane=client)

    # --- attachments: upload ----------------------------------------------------------------
    content = base64.b64encode("zażółć gęślą jaźń\n".encode()).decode()
    upload = b.api("zalacznik dodaj", "t-admin", "zalacznikDodaj", klientId=client_id, nazwa="C:\\dir/sub\\plik.txt",
                   tresc=content[:10] + "\n " + content[10:])
    upload_id = (upload.get("dane") or {}).get("id")
    b.api("zalacznik pobierz new", "t-admin", "zalacznikPobierz", id=upload_id, klientId=client_id)
    b.api("zalacznik bad base64", "t-admin", "zalacznikDodaj", klientId=client_id, nazwa="a.txt", tresc="@@@")
    b.api("zalacznik no padding", "t-admin", "zalacznikDodaj", klientId=client_id, nazwa="a.txt", tresc="YWJj ZA")
    b.api("zalacznik empty", "t-admin", "zalacznikDodaj", klientId=client_id, nazwa="a.txt", tresc="")
    b.api("zalacznik no name", "t-admin", "zalacznikDodaj", klientId=client_id, nazwa="dir/", tresc=content)
    b.api("zalacznik out of scope", "t-admin-z", "zalacznikDodaj", klientId=1, nazwa="a.txt", tresc=content)
    b.api("lista zalaczniki of new client", "t-admin", "lista", typ="zalaczniki", klientId=client_id)

    # --- deleting -----------------------------------------------------------------------------
    b.api("usun as pracownik", "t-prac", "usun", typ="kontakty", id=contact_id)
    b.api("usun unknown type as pracownik", "t-prac", "usun", typ="nieznany", id=1)
    b.api("usun kontakt as kierownik", "t-kier", "usun", typ="kontakty", id=contact_id)
    b.api("usun kontakt again", "t-kier", "usun", typ="kontakty", id=contact_id)
    b.api("usun zalacznik type", "t-admin", "usun", typ="zalaczniki", id=upload_id)
    b.api("usun klient with children", "t-admin", "usun", typ="klienci", id=client_id)
    b.api("usun scoped klient", "t-admin-z", "usun", typ="klienci", id=scoped_id)
    b.api("usun out of scope", "t-admin-z", "usun", typ="klienci", id=1)
    b.api("usun no id", "t-admin", "usun", typ="sprawy")

    # --- accounts -----------------------------------------------------------------------------
    b.api("konta as pracownik", "t-prac", "konta")
    b.api("konta as kierownik", "t-kier", "konta")
    b.api("konta as admin", "t-admin", "konta")
    b.api("konta as scoped admin", "t-admin-z", "konta")
    new_password = secrets.token_urlsafe(12)
    b.api("kontoDodaj", "t-admin", "kontoDodaj", login="t-nowy", nazwa=" Nowy ", rola="pracownik", haslo=new_password,
          zakres=" ")
    b.api("kontoDodaj duplicate", "t-admin", "kontoDodaj", login="t-nowy", nazwa="X", rola="pracownik",
          haslo=new_password)
    b.api("kontoDodaj bad login", "t-admin", "kontoDodaj", login="Zły Login", nazwa="X", rola="pracownik",
          haslo=new_password)
    b.api("kontoDodaj bad scope", "t-admin", "kontoDodaj", login="t-zakres", nazwa="X", rola="pracownik",
          haslo=new_password, zakres="ZŁY")
    b.api("kontoDodaj short password", "t-admin", "kontoDodaj", login="t-krotkie", nazwa="X", rola="pracownik",
          haslo="short")
    b.api("kontoDodaj bad role", "t-admin", "kontoDodaj", login="t-rola", nazwa="X", rola="szef", haslo=new_password)
    b.api("kontoDodaj no name", "t-admin", "kontoDodaj", login="t-bez", nazwa=" ", rola="pracownik",
          haslo=new_password)
    b.api("kontoDodaj scoped admin forces scope", "t-admin-z", "kontoDodaj", login="t-zakresowy", nazwa="Z",
          rola="pracownik", haslo=new_password, zakres="inny")
    b.api("konta after adds", "t-admin", "konta")
    b.api("login new account", "t-nowy", "logowanie", login="t-nowy", haslo=new_password)
    b.api("ja new account", "t-nowy", "ja")

    b.api("kontoZmien name only", "t-admin", "kontoZmien", login="t-nowy", nazwa="Nowa nazwa", rola="pracownik")
    b.api("session survives name change", "t-nowy", "ja")
    b.api("kontoZmien password", "t-admin", "kontoZmien", login="t-nowy", nazwa="Nowa nazwa", rola="pracownik",
          haslo=secrets.token_urlsafe(12))
    b.api("session dropped after password change", "t-nowy", "ja")
    b.api("kontoZmien missing", "t-admin", "kontoZmien", login="nie-ma", nazwa="X", rola="pracownik")
    b.api("kontoZmien own role", "t-admin", "kontoZmien", login="t-admin", nazwa="X", rola="pracownik")
    b.api("kontoZmien other scope", "t-admin-z", "kontoZmien", login="t-kier", nazwa="X", rola="pracownik")
    b.api("kontoUsun self", "t-admin", "kontoUsun", login="t-admin")
    b.api("kontoDodaj lone scoped admin", "t-admin", "kontoDodaj", login="t-samotny", nazwa="S", rola="admin",
          haslo=new_password, zakres="samotny")
    b.api("kontoUsun last admin in scope", "t-admin", "kontoUsun", login="t-samotny")
    b.api("kontoZmien demote last admin", "t-admin", "kontoZmien", login="t-samotny", nazwa="S", rola="kierownik")
    b.api("kontoUsun", "t-admin", "kontoUsun", login="t-nowy")
    b.api("konta final", "t-admin", "konta")
    b.api("konta mutation as pracownik", "t-prac", "kontoUsun", login="t-nowy")

    # --- RAG page -----------------------------------------------------------------------------
    b.rag("rag anonymous", None, None)
    b.rag("rag get", "t-admin", None)
    b.rag("rag empty question", "t-admin", "")
    b.rag("rag question no hits", "t-admin", "qqqzzz xxyyzz")
    b.rag("rag question inflected", "t-admin", "Jakie są warunki reklamacji i zwrotu towaru?")
    b.rag("rag question", "t-admin", "W jakim terminie składa się reklamację?")
    b.rag("rag question scoped", "t-prac", "W jakim terminie składa się reklamację?")

    # --- logout -------------------------------------------------------------------------------
    b.api("wyloguj", "t-admin", "wyloguj")
    b.api("ja after logout", "t-admin", "ja")


def short(value, limit=400) -> str:
    text = json.dumps(value, ensure_ascii=False, sort_keys=True)
    return text if len(text) <= limit else text[:limit] + f"... ({len(text)} chars)"


def fingerprint(exchange: Exchange) -> dict:
    canonical = json.dumps(exchange.body, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    kod = exchange.body.get("kod") if isinstance(exchange.body, dict) else None
    return {"step": exchange.step, "status": exchange.status, "kod": kod,
            "sha256": hashlib.sha256(canonical.encode()).hexdigest()}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--url", required=True, help="portal address, e.g. http://127.0.0.1:8083")
    parser.add_argument("--project", required=True, help="docker compose project of that stack")
    parser.add_argument("--reference", type=Path, default=REFERENCE)
    parser.add_argument("--record", action="store_true", help="write the reference instead of checking it")
    parser.add_argument("--summary", action="store_true", help="print one line per exchange")
    args = parser.parse_args()

    backend = Backend(args.url.rstrip("/"), args.project)
    password = secrets.token_urlsafe(16)
    create_test_accounts(backend.project, password)
    scenario(backend, password)
    actual = [fingerprint(exchange) for exchange in backend.transcript]
    if args.summary:
        for exchange in backend.transcript:
            print(f"{exchange.status} {exchange.step:42} {short(exchange.body, 110)}")

    if args.record:
        args.reference.write_text(json.dumps({"exchanges": actual}, ensure_ascii=False, indent=1) + "\n")
        print(f"Recorded {len(actual)} exchanges to {args.reference}")
        return 0

    expected = json.loads(args.reference.read_text())["exchanges"]
    if [e["step"] for e in expected] != [a["step"] for a in actual]:
        print("Scenario steps differ from the reference: re-record it after changing the scenario.")
        return 1
    mismatches = 0
    for want, got, exchange in zip(expected, actual, backend.transcript):
        if want != got:
            mismatches += 1
            print(f"MISMATCH {got['step']}")
            print(f"  expected: status {want['status']}, kod {want['kod']}")
            print(f"  actual:   status {got['status']}, kod {got['kod']}: {short(exchange.body)}")
    print(f"{len(actual)} exchanges checked against the reference, {mismatches} mismatches")
    return 1 if mismatches else 0


if __name__ == "__main__":
    sys.exit(main())
