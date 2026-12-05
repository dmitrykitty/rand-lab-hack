"""Odzyskuje załączniki LGC1 i porównuje je z metadanymi Firebird."""

import argparse
import base64
import hashlib
import hmac
import json
import re
from pathlib import Path
from tempfile import NamedTemporaryFile

from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

ROOT = Path(__file__).resolve().parents[1]
PLIKI = ROOT / "materialy/pliki"
LEGACY_CORE = ROOT / "materialy/legacy-core/legacycore.exe"
# Offsety: 3 bajty w odwrotnej kolejności, 4 bajty XOR, tekst Base64 do NUL.
BUILDY = {
    "0950254884f1305c10da8dea7a738fba53d602394c243c844c96ba71f5eebfcc": (0x2539E, 0x253B0),
    "7c31c45c39565b60552b1a25253203de1542075eb6e7ded9fc79613c0ab502fb": (0x255DE, 0x25600),
}


def haslo_legacy(sciezka: Path = LEGACY_CORE) -> bytes:
    exe = sciezka.read_bytes()
    build = BUILDY.get(hashlib.sha256(exe).hexdigest())
    if build is None:
        raise ValueError(f"Nieznana wersja legacycore.exe: {sciezka}")
    maska_offset, zakodowane_offset = build
    trzy = exe[maska_offset:maska_offset + 3]
    cztery = exe[maska_offset + 3:maska_offset + 7]
    maska = bytearray(bajt ^ 0x21 for bajt in cztery)
    maska.extend(reversed(trzy))
    stan = 43
    for _ in range(4):
        stan = (5 * stan + 17) & 0xFF
        maska.append(stan)
    zakodowane = base64.b64decode(exe[zakodowane_offset:].split(b"\0", 1)[0], validate=True)
    return bytes(bajt ^ maska[i % len(maska)] for i, bajt in enumerate(zakodowane))


def odszyfruj(dane: bytes, haslo: bytes) -> bytes:
    if not dane.startswith(b"LGC1") or len(dane) < 84 or (len(dane) - 68) % 16:
        raise ValueError("Nieprawidłowy nagłówek lub długość pliku LGC1")
    klucze = hashlib.pbkdf2_hmac("sha256", haslo, dane[4:20], 100_000, dklen=64)
    if not hmac.compare_digest(hmac.digest(klucze[32:], dane[:-32], "sha256"), dane[-32:]):
        raise ValueError("Nieprawidłowy HMAC pliku LGC1")
    deszyfrator = Cipher(algorithms.AES(klucze[:32]), modes.CBC(dane[20:36])).decryptor()
    bloki = deszyfrator.update(dane[36:-32]) + deszyfrator.finalize()
    unpad = padding.PKCS7(128).unpadder()
    return unpad.update(bloki) + unpad.finalize()


def plik_ze_zrzutu(rekord: dict, katalog: Path, haslo: bytes) -> bytes:
    guid = rekord["plik"]
    if not re.fullmatch(r"[0-9a-f]{32}", guid):
        raise ValueError("Nieprawidłowy GUID załącznika")
    rozmiar = int(rekord["rozmiar"])
    if not 0 <= rozmiar <= 50 * 1024 * 1024:
        raise ValueError("Rozmiar załącznika poza zakresem LGC1")
    limit = (rozmiar // 16 + 1) * 16 + 68
    with (katalog / f"{guid}.enc").open("rb") as plik:
        dane = plik.read(limit + 1)
    if len(dane) != limit:
        raise ValueError("Rozmiar kontenera nie odpowiada metadanym Firebird")
    tresc = odszyfruj(dane, haslo)
    if len(tresc) != rozmiar or hashlib.sha256(tresc).hexdigest() != rekord["sha256"].lower():
        raise ValueError("Rozmiar lub SHA-256 nie zgadza się z Firebirdem")
    return tresc


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zrzut", type=Path)
    parser.add_argument("--pliki", type=Path, default=PLIKI)
    parser.add_argument("--legacy-core", type=Path, default=LEGACY_CORE)
    parser.add_argument("--wyjscie", type=Path, help="Zapisuje pliki jako <GUID>.bin")
    args = parser.parse_args()
    zrzut = json.loads(args.zrzut.read_text(encoding="utf-8"))
    if zrzut["bledy"]:
        parser.exit(1, "Zrzut Firebird zawiera błędy.\n")
    haslo = haslo_legacy(args.legacy_core)
    rekordy = zrzut["zalaczniki"]
    if args.wyjscie:
        args.wyjscie.mkdir(parents=True, exist_ok=True, mode=0o700)

    poprawne = 0
    for rekord in rekordy:
        try:
            tresc = plik_ze_zrzutu(rekord, args.pliki, haslo)
            if args.wyjscie:
                with NamedTemporaryFile(dir=args.wyjscie, delete=False) as plik:
                    tymczasowy = Path(plik.name)
                    try:
                        plik.write(tresc)
                        plik.close()
                        tymczasowy.replace(args.wyjscie / f"{rekord['plik']}.bin")
                    finally:
                        tymczasowy.unlink(missing_ok=True)
            poprawne += 1
        except (ValueError, KeyError, TypeError, OSError) as exc:
            print(f"Załącznik {rekord.get('id')}: {exc}")
    print(f"Zweryfikowane załączniki (rozmiar i SHA-256): {poprawne}/{len(rekordy)}")
    if poprawne != len(rekordy):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
