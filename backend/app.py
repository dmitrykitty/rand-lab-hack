"""Punkt wejścia WSGI dla frontendu EpPKa i wyszukiwarki regulaminów."""

import json
import logging
import os
import time
from http import HTTPStatus
from pathlib import Path
from urllib.parse import parse_qs

from cryptography.exceptions import InvalidTag

from migracja.krypto import klucz_usb, ramka_odszyfruj, ramka_zaszyfruj

from . import konta, rag, rekordy
from .rekordy import BladAPI

MAX_BODY = 40 * 1024 * 1024


def polaczenie():
    import psycopg
    from psycopg.rows import dict_row

    return psycopg.connect(
        host=os.environ.get("PGHOST", "postgres"), dbname=os.environ.get("PGDATABASE", "crm"),
        user=os.environ.get("PGUSER", "crm"), password=os.environ["PGPASSWORD"],
        row_factory=dict_row, connect_timeout=5,
    )


def odpowiedz(start_response, status: int, dane: str, *, typ="text/plain", naglowki=()):
    tresc = dane.encode("utf-8")
    start_response(f"{status} {HTTPStatus(status).phrase}", [
        ("Content-Type", f"{typ}; charset=utf-8"), ("Content-Length", str(len(tresc))),
        ("Cache-Control", "no-store"), *naglowki,
    ])
    return [tresc]


def cialo(environ, limit: int) -> bytes:
    rozmiar = int(environ.get("CONTENT_LENGTH") or 0)
    if not 0 <= rozmiar <= limit:
        raise BladAPI(413, "Żądanie jest za duże.")
    return environ["wsgi.input"].read(rozmiar)


def wykonaj(db, operacja: str, wejscie: dict, konto: dict):
    if operacja == "ja":
        return konta.dane_publiczne(konto)
    if operacja in konta.OPERACJE:
        return konta.obsluz(db, operacja, wejscie, konto)
    if operacja in rekordy.OPERACJE:
        return rekordy.obsluz(db, operacja, wejscie, konto)
    raise BladAPI(400, "Nieznana operacja.")


def api(environ, start_response, klucz: bytes, sesje: bytes):
    if "HTTP_X_CRM" not in environ:
        return odpowiedz(start_response, 403, "Brak naglowka X-CRM")
    try:
        ramka = json.loads(cialo(environ, MAX_BODY))
        wejscie = json.loads(ramka_odszyfruj(klucz, ramka))
        if not isinstance(wejscie, dict):
            raise ValueError()
    except BladAPI as exc:
        return odpowiedz(start_response, exc.kod, str(exc))
    except (ValueError, KeyError, TypeError, InvalidTag):
        return odpowiedz(start_response, 400, "Nieprawidlowa ramka")

    operacja = rekordy.tekst(wejscie, "op")
    secure = environ.get("wsgi.url_scheme") == "https" or os.environ.get("CRM_SECURE_COOKIE") == "1"
    naglowki = []
    try:
        with polaczenie() as db:
            if operacja == "logowanie":
                konto = konta.logowanie(db, wejscie)
                naglowki.append(konta.ustaw_cookie(konta.wydaj_sesje(sesje, konto), secure))
                dane = konta.dane_publiczne(konto)
            else:
                sesja = konta.odczytaj_sesje(sesje, environ.get("HTTP_COOKIE", ""))
                if operacja in konta.MUTACJE and sesja:
                    db.execute("LOCK TABLE konta IN SHARE ROW EXCLUSIVE MODE")
                konto = konta.konto_z_sesji(db, sesja)
                if konto is None:
                    raise BladAPI(401, "Zaloguj się.")
                if operacja == "wyloguj":
                    naglowki.append(konta.ustaw_cookie("", secure, usun=True))
                    dane = None
                else:
                    dane = wykonaj(db, operacja, wejscie, konto)
                    if sesja and sesja[2] - time.time() < konta.CZAS_SESJI / 2:
                        naglowki.append(konta.ustaw_cookie(konta.wydaj_sesje(sesje, konto), secure))
        wynik = {"kod": 200, "dane": dane}
    except BladAPI as exc:
        wynik = {"kod": exc.kod, "blad": str(exc)}
        naglowki.clear()
    except Exception as exc:
        naglowki.clear()
        if getattr(exc, "sqlstate", None) == "23503":
            wynik = {"kod": 400, "blad": "Pozycja ma powiązane dane albo wybrany klient już nie istnieje."}
        else:
            logging.error("Nieudane żądanie CRM (%s).", type(exc).__name__)
            wynik = {"kod": 500, "blad": "Błąd serwera."}

    return odpowiedz(start_response, 200, ramka_zaszyfruj(klucz, json.dumps(wynik, ensure_ascii=False).encode()),
                     typ="application/json", naglowki=naglowki)


def obsluga_rag(environ, start_response, sesje: bytes):
    sesja = konta.odczytaj_sesje(sesje, environ.get("HTTP_COOKIE", ""))
    pytanie = ""
    fragmenty = []
    html = "text/html"
    try:
        if sesja is None:
            raise BladAPI(401, "Zaloguj się w portalu klienta, aby wyszukiwać regulaminy.")
        if environ["REQUEST_METHOD"] == "POST":
            if environ.get("HTTP_SEC_FETCH_SITE", "same-origin") != "same-origin":
                raise BladAPI(403, "Niedozwolone źródło żądania.")
            formularz = parse_qs(cialo(environ, 16 * 1024).decode("utf-8"))
            pytanie = formularz.get("pytanie", [""])[0].strip()
            if not 1 <= len(pytanie) <= 500 or "\0" in pytanie:
                raise BladAPI(400, "Wpisz pytanie o długości do 500 znaków.")
        with polaczenie() as db:
            konto = konta.konto_z_sesji(db, sesja)
            if konto is None:
                raise BladAPI(401, "Zaloguj się w portalu klienta, aby wyszukiwać regulaminy.")
            if pytanie:
                fragmenty = rag.szukaj(db, pytanie, konto["zakres"])
        wynik = rag.odpowiedz(pytanie, fragmenty) if pytanie else ""
        return odpowiedz(start_response, 200, rag.strona(pytanie, wynik, fragmenty), typ=html)
    except BladAPI as exc:
        return odpowiedz(start_response, exc.kod, rag.strona(pytanie, fragmenty=fragmenty, blad=str(exc)), typ=html)
    except ValueError:
        return odpowiedz(start_response, 400, rag.strona(blad="Nieprawidłowe pytanie."), typ=html)
    except Exception as exc:
        logging.error("Nieudane żądanie RAG (%s).", type(exc).__name__)
        return odpowiedz(start_response, 500, rag.strona(blad="Błąd serwera."), typ=html)


def utworz_aplikacje(klucz: bytes, sesje: bytes):
    if len(klucz) != 32 or len(sesje) < 32:
        raise ValueError("Nieprawidłowa długość klucza API lub sesji")

    def app(environ, start_response):
        sciezka, metoda = environ["PATH_INFO"], environ["REQUEST_METHOD"]
        if sciezka == "/api" and metoda == "POST":
            return api(environ, start_response, klucz, sesje)
        if sciezka == "/rag" and metoda in {"GET", "POST"}:
            return obsluga_rag(environ, start_response, sesje)
        if sciezka == "/zdrowie" and metoda == "GET":
            return odpowiedz(start_response, 200, "ok")
        return odpowiedz(start_response, 404, "Nie znaleziono.")

    return app


def z_konfiguracji():
    root = Path(__file__).resolve().parents[1]
    klucz = klucz_usb(os.environ.get("CRM_USB_KEY", root / "materialy/klucz-usb/klucz.bin"))
    sesje = bytes.fromhex(os.environ["CRM_SESSION_KEY"])
    return utworz_aplikacje(klucz, sesje)
