"""Przygotowuje transakcyjny import PostgreSQL ze zweryfikowanego zestawu Firebird."""

import argparse
import json
from datetime import date
from decimal import Decimal
from pathlib import Path
from tempfile import NamedTemporaryFile
from typing import TextIO

from .krypto import POLA
from .schemat import DATY, KOLUMNY
from .zalaczniki import LEGACY_CORE, PLIKI, haslo_legacy, plik_ze_zrzutu


def copy_wartosc(wartosc: object) -> str:
    if wartosc is None:
        return r"\N"
    if isinstance(wartosc, bytes):
        wartosc = "\\x" + wartosc.hex()
    return str(wartosc).replace("\\", "\\\\").replace("\t", r"\t").replace("\n", r"\n").replace("\r", r"\r")


def tabele() -> dict[str, list[str]]:
    wynik = {
        typ: (["id"] if typ == "klienci" else ["id", "klient_id"]) + pola
        for typ, pola in POLA.items()
    }
    wynik["zalaczniki"].append("tresc")
    wynik["konta"] = ["login", "nazwa", "rola", "zakres", "skrot_hasla"]
    wynik["zakresy"] = ["klient_id", "zakres"]
    return wynik


def rekord_sql(rekord: dict, pola: list[str]) -> str:
    wartosci = []
    for pole in pola:
        wartosc = rekord[pole]
        if pole in DATY:
            wartosc = date.fromisoformat(wartosc) if wartosc else None
        elif pole == "wartosc":
            wartosc = Decimal(wartosc) if wartosc else None
        wartosci.append(copy_wartosc(wartosc))
    return "\t".join(wartosci)


def generuj(zrzut: dict, katalog: Path, core: Path, wyjscie: TextIO) -> dict[str, int]:
    if zrzut["bledy"]:
        raise ValueError("Zrzut Firebird zawiera błędy")
    tabele_docelowe = tabele()
    haslo = haslo_legacy(core)
    wyjscie.write("\\set ON_ERROR_STOP on\nBEGIN;\nSET LOCAL client_encoding = 'UTF8';\n")
    wyjscie.write(f"LOCK TABLE {', '.join(tabele_docelowe)} IN ACCESS EXCLUSIVE MODE;\n")
    warunki = " OR ".join(f"EXISTS (SELECT 1 FROM {tabela})" for tabela in tabele_docelowe)
    wyjscie.write(f"DO $$ BEGIN IF {warunki} THEN RAISE EXCEPTION 'Baza docelowa zawiera dane'; END IF; END $$;\n")

    liczby = {}
    for tabela, pola in tabele_docelowe.items():
        kolumny = ", ".join(KOLUMNY.get(pole, pole) for pole in pola)
        wyjscie.write(f"COPY {tabela} ({kolumny}) FROM STDIN;\n")
        for rekord in zrzut[tabela]:
            try:
                if tabela == "zalaczniki":
                    rekord = {**rekord, "tresc": plik_ze_zrzutu(rekord, katalog, haslo)}
                wyjscie.write(rekord_sql(rekord, pola) + "\n")
            except (ValueError, KeyError, TypeError, OSError) as exc:
                raise ValueError(f"Tabela {tabela}, rekord {rekord.get('id', '?')}: {exc}") from exc
        wyjscie.write("\\.\n")
        liczby[tabela] = len(zrzut[tabela])
        if "id" in pola:
            kolejny_id = max((int(row["id"]) for row in zrzut[tabela]), default=0) + 1
            wyjscie.write(f"ALTER SEQUENCE {tabela}_id_seq RESTART WITH {kolejny_id};\n")

    wyjscie.write("COMMIT;\n")
    wyjscie.write("\nUNION ALL\n".join(f"SELECT '{tabela}' AS tabela, count(*) AS liczba FROM {tabela}" for tabela in liczby) + ";\n")
    return liczby


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zrzut", type=Path)
    parser.add_argument("wyjscie", type=Path)
    parser.add_argument("--pliki", type=Path, default=PLIKI)
    parser.add_argument("--legacy-core", type=Path, default=LEGACY_CORE)
    args = parser.parse_args()
    zrzut = json.loads(args.zrzut.read_text(encoding="utf-8"))
    with NamedTemporaryFile(mode="w", encoding="utf-8", dir=args.wyjscie.parent, delete=False) as plik:
        tymczasowy = Path(plik.name)
        try:
            liczby = generuj(zrzut, args.pliki, args.legacy_core, plik)
            plik.close()
            tymczasowy.replace(args.wyjscie)
        finally:
            tymczasowy.unlink(missing_ok=True)
    for tabela, liczba in liczby.items():
        print(f"{tabela:12} {liczba}")


if __name__ == "__main__":
    main()
