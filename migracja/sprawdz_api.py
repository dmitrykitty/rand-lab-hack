"""Sprawdza logowanie, sesję, listy i zawartość widocznych załączników przez /api."""

import argparse
import base64
import getpass
import hashlib
import json
from http.cookiejar import CookieJar
from urllib.request import HTTPCookieProcessor, Request, build_opener

from .krypto import ROOT, klucz_usb, ramka_odszyfruj, ramka_zaszyfruj


def sprawdz(url: str, login: str, haslo: str) -> None:
    klucz = klucz_usb(ROOT / "materialy/klucz-usb/klucz.bin")
    klient = build_opener(HTTPCookieProcessor(CookieJar()))

    def api(op: str, *, kod=200, **parametry):
        dane = ramka_zaszyfruj(klucz, json.dumps({"op": op, **parametry}, ensure_ascii=False).encode())
        request = Request(url.rstrip("/") + "/api", dane.encode(), {"Content-Type": "application/json", "X-CRM": "1"})
        with klient.open(request, timeout=30) as response:
            wynik = json.loads(ramka_odszyfruj(klucz, json.load(response)))
        if wynik["kod"] != kod:
            raise RuntimeError(f"{op}: oczekiwano {kod}, otrzymano {wynik['kod']}")
        return wynik.get("dane")

    konto = api("logowanie", login=login, haslo=haslo)
    if konto["login"] != login or api("ja") != konto:
        raise RuntimeError("Dane sesji nie odpowiadają kontu")
    klienci = api("lista", typ="klienci")
    identyfikatory = {r["id"] for r in klienci}
    if klienci and api("jeden", typ="klienci", id=klienci[0]["id"]) != klienci[0]:
        raise RuntimeError("Szczegóły klienta różnią się od danych z listy")
    pliki = api("lista", typ="zalaczniki")
    for rekord in pliki:
        if rekord["klientId"] not in identyfikatory:
            raise RuntimeError("Załącznik należy do niewidocznego klienta")
        odpowiedz = api("zalacznikPobierz", id=rekord["id"], klientId=rekord["klientId"])
        tresc = base64.b64decode(odpowiedz["tresc"], validate=True)
        meta = rekord["dane"]
        if len(tresc) != int(meta["rozmiar"]) or hashlib.sha256(tresc).hexdigest() != meta["sha256"]:
            raise RuntimeError(f"Nieprawidłowa zawartość załącznika {rekord['id']}")
    api("wyloguj")
    api("ja", kod=401)
    print(f"API OK. Widoczni klienci: {len(klienci)}, sprawdzone załączniki: {len(pliki)}.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("url")
    parser.add_argument("login")
    args = parser.parse_args()
    sprawdz(args.url, args.login, getpass.getpass("Hasło: "))
