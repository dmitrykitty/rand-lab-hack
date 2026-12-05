"""Zrzut pełnej bazy Firebird do JSON z odszyfrowanymi rekordami.

Użycie: python zrzut_firebird.py [wyjscie.json]
Zmienne: FB_DSN (domyślnie 127.0.0.1/3050:/var/lib/firebird/data/crm.fdb), FB_USER, FB_PASSWORD.
"""
import argparse
import json
import os
from pathlib import Path
from tempfile import NamedTemporaryFile

from firebird.driver import connect

if __package__:
    from . import krypto
else:
    import krypto

DSN = os.environ.get("FB_DSN", "127.0.0.1/3050:/var/lib/firebird/data/crm.fdb")
USER = os.environ.get("FB_USER", "SYSDBA")
PASSWORD = os.environ.get("FB_PASSWORD", "stara-baza")


def zrzut(dll: Path = krypto.PELNE_API) -> dict:
    haslo = krypto.haslo_rekordow(dll)
    wynik: dict = {"bledy": []}
    with connect(DSN, user=USER, password=PASSWORD, charset="UTF8") as con:
        cur = con.cursor()
        for typ, tabela in krypto.TABELE.items():
            kolumny = "K, CAST(NULL AS INTEGER), B" if typ == "klienci" else "K, R, B"
            if typ == "zalaczniki":
                kolumny += ", X"
            cur.execute(f"SELECT {kolumny} FROM {tabela} ORDER BY K")
            wiersze = []
            for w in cur.fetchall():
                try:
                    pola = krypto.rekord_na_pola(typ, w[2], haslo)
                except Exception as e:  # noqa: BLE001
                    wynik["bledy"].append({"typ": typ, "id": w[0], "blad": str(e)})
                    continue
                rek = {"id": w[0], **({} if typ == "klienci" else {"klient_id": w[1]}), **pola}
                if typ == "zalaczniki":
                    rek["plik"] = w[3].strip()
                wiersze.append(rek)
            wynik[typ] = wiersze

        cur.execute(f"SELECT K, B FROM {krypto.TABELA_KONTA} ORDER BY K")
        wynik["konta"] = []
        for identyfikator, blob in cur.fetchall():
            try:
                wynik["konta"].append(krypto.konto_z_rekordu(blob, haslo))
            except (ValueError, KeyError, TypeError) as exc:
                wynik["bledy"].append({"typ": "konta", "id": identyfikator, "blad": str(exc)})

        cur.execute(f"SELECT K, Z FROM {krypto.TABELA_ZAKRESY} ORDER BY K")
        wynik["zakresy"] = [{"klient_id": k, "zakres": z.strip()} for k, z in cur.fetchall()]
    return wynik


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("wyjscie", type=Path, nargs="?", default=Path("zrzut.json"))
    parser.add_argument("--dll", type=Path, default=krypto.PELNE_API)
    args = parser.parse_args()
    dane = zrzut(args.dll)
    with NamedTemporaryFile(mode="w", encoding="utf-8", dir=args.wyjscie.parent, delete=False) as plik:
        tymczasowy = Path(plik.name)
        try:
            json.dump(dane, plik, ensure_ascii=False, indent=1)
            plik.close()
            tymczasowy.replace(args.wyjscie)
        finally:
            tymczasowy.unlink(missing_ok=True)
    for k, v in dane.items():
        print(f"{k:12} {len(v)}")
    if dane["bledy"]:
        raise SystemExit(1)
