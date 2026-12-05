"""Konta oraz podpisane sesje portalu."""

import base64
import hashlib
import hmac
import json
import re
import time
from http.cookies import CookieError, SimpleCookie

from migracja.krypto import haslo_skrot, haslo_sprawdz

from .rekordy import BladAPI, brak, tekst, zabronione

COOKIE = "crm_sesja_nowa"
CZAS_SESJI = 1800
KOLUMNY = "login, nazwa, rola, zakres"
OPERACJE = {"konta", "kontoDodaj", "kontoZmien", "kontoUsun"}
MUTACJE = OPERACJE - {"konta"}


def ustaw_cookie(wartosc: str, secure: bool, usun: bool = False) -> tuple[str, str]:
    dodatki = ("; Secure" if secure else "") + ("; Max-Age=0" if usun else "")
    return "Set-Cookie", f"{COOKIE}={wartosc}; Path=/; HttpOnly; SameSite=Strict{dodatki}"


def odcisk(konto: dict) -> str:
    dane = json.dumps([konto["rola"], konto["zakres"], konto["skrot_hasla"]]).encode()
    return hashlib.sha256(dane).hexdigest()


def wydaj_sesje(klucz: bytes, konto: dict) -> str:
    dane = json.dumps([konto["login"], odcisk(konto), int(time.time()) + CZAS_SESJI]).encode()
    ladunek = base64.urlsafe_b64encode(dane).decode("ascii")
    return f"{ladunek}.{hmac.digest(klucz, dane, 'sha256').hex()}"


def odczytaj_sesje(klucz: bytes, cookie: str) -> tuple[str, str, int] | None:
    try:
        ciasteczka = SimpleCookie(cookie)
        if COOKIE not in ciasteczka:
            return None
        ladunek, podpis = ciasteczka[COOKIE].value.split(".", 1)
        dane = base64.b64decode(ladunek, altchars=b"-_", validate=True)
        if not hmac.compare_digest(podpis.encode("ascii"), hmac.digest(klucz, dane, "sha256").hex().encode()):
            return None
        login, wzorzec, wygasa = json.loads(dane)
        if wygasa > time.time():
            return login, wzorzec, wygasa
    except (ValueError, CookieError, TypeError):
        return None
    return None


def uzytkownik(db, login: str) -> dict | None:
    if not login or "\0" in login:
        return None
    return db.execute(f"SELECT {KOLUMNY}, skrot_hasla FROM konta WHERE login = %s", (login,)).fetchone()


def konto_z_sesji(db, sesja: tuple[str, str, int] | None) -> dict | None:
    if sesja is None:
        return None
    login, wzorzec, _ = sesja
    konto = uzytkownik(db, login)
    if konto is not None and hmac.compare_digest(odcisk(konto), wzorzec):
        return konto
    return None


def dane_publiczne(konto: dict) -> dict:
    return {pole: konto[pole] for pole in ("login", "nazwa", "rola", "zakres")}


def logowanie(db, wejscie: dict) -> dict:
    login = tekst(wejscie, "login").strip()
    haslo = tekst(wejscie, "haslo")
    if 0 < len(login) <= 30 and 0 < len(haslo) <= 100:
        konto = uzytkownik(db, login)
        if konto and haslo_sprawdz(haslo, konto["skrot_hasla"]):
            return konto
        if not konto:
            hashlib.pbkdf2_hmac("sha256", haslo.encode(), bytes(16), 100_000)
    time.sleep(0.5)
    raise BladAPI(401, "Nieprawidłowy login lub hasło.")


def obsluz(db, operacja: str, wejscie: dict, administrator: dict):
    if administrator["rola"] != "admin":
        raise zabronione()
    zakres = administrator["zakres"]
    if operacja == "konta":
        warunek = " WHERE zakres = %s" if zakres is not None else ""
        parametry = (zakres,) if zakres is not None else ()
        return db.execute(f'SELECT {KOLUMNY} FROM konta{warunek} ORDER BY login COLLATE "C"', parametry).fetchall()

    login = tekst(wejscie, "login").strip()
    dotychczasowe = uzytkownik(db, login)
    if operacja == "kontoDodaj":
        if dotychczasowe is not None:
            raise BladAPI(400, "Taki login już istnieje.")
        nazwa, rola, zakres_nowy, haslo = waliduj(wejscie, login, zakres, dodaj=True)
        db.execute("INSERT INTO konta (login, nazwa, rola, zakres, skrot_hasla) VALUES (%s, %s, %s, %s, %s)",
                   (login, nazwa, rola, zakres_nowy, haslo_skrot(haslo)))
        return None
    if dotychczasowe is None or (zakres is not None and zakres != dotychczasowe["zakres"]):
        raise brak()

    usuwanie = operacja == "kontoUsun"
    if usuwanie:
        if login == administrator["login"]:
            raise BladAPI(400, "Nie możesz usunąć własnego konta.")
        rola = None
    else:
        nazwa, rola, _, haslo = waliduj(wejscie, login, zakres, dodaj=False)
        if login == administrator["login"] and rola != "admin":
            raise BladAPI(400, "Nie możesz odebrać sobie roli administratora.")

    if dotychczasowe["rola"] == "admin" and rola != "admin":
        pozostali = db.execute(
            "SELECT 1 FROM konta WHERE rola = 'admin' AND zakres IS NOT DISTINCT FROM %s AND login <> %s LIMIT 1",
            (dotychczasowe["zakres"], login),
        ).fetchone()
        if not pozostali:
            raise BladAPI(400, "Nie można zmienić roli ani usunąć ostatniego administratora w zakresie.")
    if usuwanie:
        db.execute("DELETE FROM konta WHERE login = %s", (login,))
    else:
        skrot = haslo_skrot(haslo) if haslo else dotychczasowe["skrot_hasla"]
        db.execute("UPDATE konta SET nazwa = %s, rola = %s, skrot_hasla = %s WHERE login = %s", (nazwa, rola, skrot, login))
    return None


def waliduj(wejscie: dict, login: str, zakres: str | None, *, dodaj: bool) -> tuple:
    nazwa = tekst(wejscie, "nazwa").strip()
    rola = tekst(wejscie, "rola")
    haslo = tekst(wejscie, "haslo")
    if dodaj:
        if not re.fullmatch(r"[a-z0-9._-]{3,30}", login):
            raise BladAPI(400, "Login musi zawierać od 3 do 30 dozwolonych znaków.")
        zakres = zakres or tekst(wejscie, "zakres").strip() or None
        if zakres is not None and not re.fullmatch(r"[a-z0-9-]{1,20}", zakres):
            raise BladAPI(400, "Nieprawidłowy zakres.")
    if not nazwa or len(nazwa) > 60 or "\0" in nazwa:
        raise BladAPI(400, "Nazwa jest wymagana (maksymalnie 60 znaków).")
    if rola not in {"pracownik", "kierownik", "admin"}:
        raise BladAPI(400, "Nieprawidłowa rola.")
    if (dodaj or haslo) and not 8 <= len(haslo) <= 100:
        raise BladAPI(400, "Hasło musi mieć od 8 do 100 znaków.")
    return nazwa, rola, zakres, haslo
