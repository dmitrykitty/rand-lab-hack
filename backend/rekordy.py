"""Walidacja i operacje na rekordach zgodne z CrmApi.dll."""

import base64
import binascii
import hashlib
import re
from datetime import date
from decimal import Decimal

from migracja.krypto import POLA
from migracja.schemat import DATY, KOLUMNY

WYMAGANE = {
    "klienci": {"nazwa", "status", "rodzaj"},
    "kontakty": {"data", "rodzaj", "temat"},
    "sprawy": {"tytul", "status", "priorytet"},
    "szanse": {"nazwa", "etap", "wartosc"},
    "zamowienia": {"numer", "data", "pozycje", "wartosc", "status"},
}
DLUGOSCI = {
    "klienci": [120, 20, 120, 30, 60, 160, 20, 100000, 20],
    "kontakty": [10, 20, 160, 2000],
    "sprawy": [160, 2000, 20, 20, 10],
    "szanse": [160, 20, 16, 10],
    "zamowienia": [30, 10, 2000, 16, 20],
}
WYBORY = {
    "klienci": {"status": {"Aktywny", "Potencjalny", "Nieaktywny"}, "rodzaj": {"Firma", "Osoba prywatna"}},
    "kontakty": {"rodzaj": {"Telefon", "Spotkanie", "E-mail", "Notatka"}},
    "sprawy": {"status": {"Nowa", "W toku", "Zamknięta"}, "priorytet": {"Niski", "Normalny", "Wysoki"}},
    "szanse": {"etap": {"Nowa", "Kwalifikacja", "Oferta", "Negocjacje", "Wygrana", "Przegrana"}},
    "zamowienia": {"status": {"Nowe", "W realizacji", "Zrealizowane", "Anulowane"}},
}
OPERACJE = {"lista", "jeden", "dodaj", "zmien", "usun", "zalacznikDodaj", "zalacznikPobierz"}


class BladAPI(Exception):
    def __init__(self, kod: int, tekst: str):
        super().__init__(tekst)
        self.kod = kod


def brak() -> BladAPI:
    return BladAPI(404, "Pozycja już nie istnieje.")


def zabronione() -> BladAPI:
    return BladAPI(403, "Twoje konto nie ma uprawnień do tej operacji.")


def tekst(dane: dict, pole: str) -> str:
    wartosc = dane.get(pole)
    return wartosc if isinstance(wartosc, str) else ""


def liczba(dane: dict, pole: str) -> int | None:
    wartosc = dane.get(pole)
    if type(wartosc) is int and -(2**31) <= wartosc < 2**31:
        return wartosc
    return None


def waliduj(typ: str, dane: dict) -> dict:
    if not isinstance(dane, dict):
        dane = {}
    wynik = {}
    for pole, limit in zip(POLA[typ], DLUGOSCI[typ], strict=True):
        wartosc = tekst(dane, pole).strip()
        if not wartosc and pole in WYMAGANE[typ]:
            raise BladAPI(400, f"Pole {pole} jest wymagane.")
        if len(wartosc) > limit or "\0" in wartosc:
            raise BladAPI(400, f"Pole {pole} ma nieprawidłową długość lub zawartość.")
        wybory = WYBORY[typ].get(pole)
        if wybory and wartosc not in wybory:
            raise BladAPI(400, f"Pole {pole} ma nieprawidłową wartość.")
        if pole in DATY:
            try:
                data = date.fromisoformat(wartosc) if wartosc else None
                if data and data.isoformat() != wartosc:
                    raise ValueError()
            except ValueError:
                raise BladAPI(400, f"Pole {pole} musi być datą RRRR-MM-DD.") from None
            wartosc = data
        if pole == "wartosc":
            if not re.fullmatch(r"(?:[0-9]+\.?[0-9]*|\.[0-9]+)", wartosc) or Decimal(wartosc) > 999999999:
                raise BladAPI(400, f"Pole {pole} musi być kwotą.")
            wartosc = Decimal(wartosc)
        wynik[KOLUMNY.get(pole, pole)] = wartosc
    return wynik


def ograniczenie(typ: str, zakres: str | None) -> tuple[str, tuple]:
    if zakres is None:
        return "", ()
    kolumna = "id" if typ == "klienci" else "klient_id"
    return f" AND {kolumna} IN (SELECT klient_id FROM zakresy WHERE zakres = %s)", (zakres,)


def klient_widoczny(db, identyfikator: int | None, zakres: str | None) -> bool:
    warunek, args = ograniczenie("klienci", zakres)
    return db.execute(f"SELECT 1 FROM klienci WHERE id = %s{warunek}", (identyfikator, *args)).fetchone() is not None


def wybierz(db, typ: str, zakres: str | None, identyfikator: int | None, klient: int | None) -> list[dict]:
    pola = POLA[typ]
    kolumny = [KOLUMNY.get(pole, pole) for pole in pola]
    relacja = "NULL AS klient_id" if typ == "klienci" else "klient_id"
    warunek, parametry = ograniczenie(typ, zakres)
    if identyfikator is not None:
        warunek += " AND id = %s"
        parametry += (identyfikator,)
    if klient is not None and typ != "klienci":
        warunek += " AND klient_id = %s"
        parametry += (klient,)
    wyniki = db.execute(f"SELECT id, {relacja}, {', '.join(kolumny)} FROM {typ} WHERE TRUE{warunek} ORDER BY id", parametry)
    return [
        {"id": row["id"], "klientId": row["klient_id"], "dane": {
            pole: "" if row[kolumna] is None else str(row[kolumna])
            for pole, kolumna in zip(pola, kolumny, strict=True)
        }} for row in wyniki
    ]


def wstaw(db, typ: str, dane: dict) -> int:
    parametry = ", ".join(["%s"] * len(dane))
    zapis = db.execute(f"INSERT INTO {typ} ({', '.join(dane)}) VALUES ({parametry}) RETURNING id", tuple(dane.values()))
    return zapis.fetchone()["id"]


def obsluz(db, operacja: str, wejscie: dict, konto: dict):
    typ = tekst(wejscie, "typ")
    identyfikator = liczba(wejscie, "id")
    klient = liczba(wejscie, "klientId")
    zakres = konto["zakres"]
    if operacja == "zalacznikDodaj":
        return zalacznik_dodaj(db, zakres, klient, wejscie)
    if operacja == "zalacznikPobierz":
        return zalacznik_pobierz(db, zakres, klient, identyfikator)
    if operacja == "usun" and konto["rola"] not in {"admin", "kierownik"}:
        raise zabronione()
    if typ not in POLA or (typ == "zalaczniki" and operacja != "lista"):
        if operacja == "jeden":
            raise brak()
        raise BladAPI(404, "Nieznany typ.")
    if operacja == "lista":
        return wybierz(db, typ, zakres, None, klient)
    if operacja == "jeden":
        if identyfikator is None:
            raise brak()
        rekordy = wybierz(db, typ, zakres, identyfikator, None)
        if not rekordy:
            raise brak()
        return rekordy[0]
    if operacja == "usun":
        usun(db, typ, identyfikator, zakres)
        return None

    dane = waliduj(typ, wejscie.get("dane"))
    if typ != "klienci":
        if not klient_widoczny(db, klient, zakres):
            raise BladAPI(400, "Wybrany klient nie istnieje.")
        dane["klient_id"] = klient
    if operacja == "dodaj":
        identyfikator = wstaw(db, typ, dane)
        if typ == "klienci" and zakres is not None:
            db.execute("INSERT INTO zakresy (klient_id, zakres) VALUES (%s, %s)", (identyfikator, zakres))
    else:
        warunek, parametry = ograniczenie(typ, zakres)
        kolumny = ", ".join(f"{pole} = %s" for pole in dane)
        if not db.execute(f"UPDATE {typ} SET {kolumny} WHERE id = %s{warunek}", (*dane.values(), identyfikator, *parametry)).rowcount:
            raise brak()
    return {"id": identyfikator}


def usun(db, typ: str, identyfikator: int | None, zakres: str | None) -> None:
    warunek, parametry = ograniczenie(typ, zakres)
    if typ == "klienci":
        widoczny = db.execute(f"SELECT id FROM klienci WHERE id = %s{warunek} FOR UPDATE", (identyfikator, *parametry)).fetchone()
        if not widoczny:
            raise brak()
        db.execute("DELETE FROM zakresy WHERE klient_id = %s", (identyfikator,))
        warunek, parametry = "", ()
    if not db.execute(f"DELETE FROM {typ} WHERE id = %s{warunek}", (identyfikator, *parametry)).rowcount:
        raise brak()


def zalacznik_dodaj(db, zakres: str | None, klient: int | None, wejscie: dict) -> dict:
    nazwa = tekst(wejscie, "nazwa").replace("\\", "/").rsplit("/", 1)[-1]
    try:
        tresc = base64.b64decode("".join(tekst(wejscie, "tresc").split()), validate=True)
    except (ValueError, binascii.Error):
        raise BladAPI(400, "Nieprawidłowa treść pliku.") from None
    if not tresc or not nazwa or "\0" in nazwa:
        raise BladAPI(400, "Nie wybrano pliku albo plik jest pusty.")
    if len(tresc) > 20 * 1024 * 1024:
        raise BladAPI(400, "Plik jest za duży (maksymalnie 20 MB).")
    if not klient_widoczny(db, klient, zakres):
        raise brak()
    dane = {"klient_id": klient, "nazwa_pliku": nazwa, "rozmiar": len(tresc),
            "sha256": hashlib.sha256(tresc).hexdigest(), "tresc": tresc}
    return {"id": wstaw(db, "zalaczniki", dane)}


def zalacznik_pobierz(db, zakres: str | None, klient: int | None, identyfikator: int | None) -> dict:
    warunek, parametry = ograniczenie("zalaczniki", zakres)
    rekord = db.execute(f"SELECT nazwa_pliku, sha256, tresc FROM zalaczniki WHERE id = %s AND klient_id = %s{warunek}",
                        (identyfikator, klient, *parametry)).fetchone()
    if not rekord:
        raise brak()
    tresc = rekord["tresc"]
    if rekord["sha256"] is not None and hashlib.sha256(tresc).hexdigest() != rekord["sha256"]:
        raise BladAPI(502, "Odszyfrowany plik nie zgadza się z sumą kontrolną.")
    return {"nazwa": rekord["nazwa_pliku"] or f"zalacznik-{identyfikator}", "tresc": base64.b64encode(tresc).decode("ascii")}
