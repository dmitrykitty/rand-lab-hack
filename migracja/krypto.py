"""Kryptografia starego systemu EpPKa (odtworzona z CrmApi.dll).

1. Klucz USB (klucz.bin): 40 znaków Ascii85 -> 32 bajty, klucz AES-256-GCM ramek /api.
2. Ramka /api (żądanie i odpowiedź): {"iv": b64(12 B), "d": b64(szyfrogram || tag 16 B)}, AES-256-GCM, bez AAD.
3. Rekordy w Firebirdzie (kolumna B): sól 16 | IV 16 | AES-256-CBC/PKCS7 | HMAC-SHA256 32.
   Klucze: PBKDF2-HMAC-SHA1(parametr z CrmApi.dll, sól, 10000) -> klucz AES 32 B | klucz HMAC 32 B.
   HMAC liczony z sól|IV|szyfrogram. Treść: JSON z kluczami "a","b","c"... (kolejność pól z POLA).
4. Hasła kont: "pbkdf2-sha256$<iter>$<b64 sól 16>$<b64 skrót 32>" (PBKDF2-HMAC-SHA256).
"""
import base64
import hashlib
import hmac
import json
import os
from functools import lru_cache
from pathlib import Path

from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

ROOT = Path(__file__).resolve().parents[1]
PELNE_API = ROOT / "materialy/crm-api/CrmApi.dll"
DEMO_API = ROOT / "materialy/stary-system/api/CrmApi.dll"
DLUGOSCI_PARAMETROW_API = {
    "346ce06f9ea4005e8d73407ef731c12db9e24fc9c635f7451a503f0cea1e38da": 28,
    "4c42ae093148a62ca6e9ff94b0f5bd97b94d68f2472a86a5c389fa9e9ba7b01c": 48,
}

# Tabele Firebirda (kolumny: K = id, R = klient, B = rekord, X = guid pliku)
TABELE = {"klienci": "T3", "kontakty": "T5", "sprawy": "T1", "szanse": "T4", "zalaczniki": "T2", "zamowienia": "T6"}
TABELA_KONTA = "T7"     # K, B (rekord konta)
TABELA_ZAKRESY = "T8"   # K = klient, Z = zakres

# Kolejność pól = litery a, b, c... w rekordzie
POLA = {
    "klienci": ["nazwa", "nip", "email", "telefon", "miasto", "adres", "status", "regulamin", "rodzaj"],
    "kontakty": ["data", "rodzaj", "temat", "tresc"],
    "sprawy": ["tytul", "opis", "status", "priorytet", "termin"],
    "szanse": ["nazwa", "etap", "wartosc", "dataZamkniecia"],
    "zamowienia": ["numer", "data", "pozycje", "wartosc", "status"],
    "zalaczniki": ["nazwaPliku", "rozmiar", "sha256"],
}
POLA_KONTA = {"a": "login", "b": "nazwa", "c": "rola", "d": "zakres", "e": "skrot_hasla"}


# --- klucz USB -------------------------------------------------------------

def klucz_usb(sciezka: str | Path) -> bytes:
    tekst = "".join(Path(sciezka).read_text(encoding="ascii").split())
    if len(tekst) != 40:
        raise ValueError("Klucz USB ma nieprawidlowa dlugosc.")
    return base64.a85decode(tekst)


# --- ramki /api --------------------------------------------------------------

def ramka_zaszyfruj(klucz: bytes, dane: bytes) -> str:
    iv = os.urandom(12)
    d = AESGCM(klucz).encrypt(iv, dane, None)
    return json.dumps({"iv": base64.b64encode(iv).decode(), "d": base64.b64encode(d).decode()}, separators=(",", ":"))


def ramka_odszyfruj(klucz: bytes, ramka: dict) -> bytes:
    iv = base64.b64decode(ramka["iv"], validate=True)
    d = base64.b64decode(ramka["d"], validate=True)
    if len(iv) != 12 or len(d) < 16:
        raise ValueError("Zla ramka")
    return AESGCM(klucz).decrypt(iv, d, None)


# --- rekordy Firebirda ---------------------------------------------------------

def haslo_rekordow(dll: Path = PELNE_API) -> bytes:
    dane = dll.read_bytes()
    dlugosc = DLUGOSCI_PARAMETROW_API.get(hashlib.sha256(dane).hexdigest())
    if dlugosc is None:
        raise ValueError(f"Nieznana wersja CrmApi.dll: {dll}")
    # Tablica napisów w obu buildach zaczyna się na 27848, parametr na indeksie 2840.
    poczatek = 27848 + 2840
    b64 = bytes(b ^ ((i & 255) ^ 0xAA) for i, b in enumerate(dane[poczatek:poczatek + dlugosc], 2840))
    return base64.b64decode(b64, validate=True)


@lru_cache(maxsize=8192)
def _klucze_rekordu(haslo: bytes, sol: bytes) -> tuple[bytes, bytes]:
    k = hashlib.pbkdf2_hmac("sha1", haslo, sol, 10000, 64)
    return k[:32], k[32:]


def rekord_odszyfruj(blob: bytes, haslo: bytes | None = None) -> str:
    if len(blob) < 80 or len(blob) % 16:
        raise ValueError("Nieprawidlowa dlugosc rekordu")
    k_aes, k_mac = _klucze_rekordu(haslo if haslo is not None else haslo_rekordow(), blob[:16])
    if not hmac.compare_digest(hmac.new(k_mac, blob[:-32], hashlib.sha256).digest(), blob[-32:]):
        raise ValueError("Nieprawidlowy HMAC")
    dec = Cipher(algorithms.AES(k_aes), modes.CBC(blob[16:32])).decryptor()
    pt = dec.update(blob[32:-32]) + dec.finalize()
    unpad = padding.PKCS7(128).unpadder()
    return (unpad.update(pt) + unpad.finalize()).decode("utf-8")


def rekord_zaszyfruj(tekst: str, haslo: bytes | None = None) -> bytes:
    sol, iv = os.urandom(16), os.urandom(16)
    k_aes, k_mac = _klucze_rekordu(haslo if haslo is not None else haslo_rekordow(), sol)
    pad = padding.PKCS7(128).padder()
    pt = pad.update(tekst.encode("utf-8")) + pad.finalize()
    enc = Cipher(algorithms.AES(k_aes), modes.CBC(iv)).encryptor()
    body = sol + iv + enc.update(pt) + enc.finalize()
    return body + hmac.new(k_mac, body, hashlib.sha256).digest()


def rekord_na_pola(typ: str, blob: bytes, haslo: bytes | None = None) -> dict:
    """Odszyfrowuje rekord i zamienia klucze a,b,c... na nazwy pól."""
    surowy = json.loads(rekord_odszyfruj(blob, haslo))
    nazwy = POLA[typ]
    return {(nazwy[ord(k) - 97] if len(k) == 1 and 0 <= ord(k) - 97 < len(nazwy) else k): v for k, v in surowy.items()}


def konto_z_rekordu(blob: bytes, haslo: bytes | None = None) -> dict:
    surowy = json.loads(rekord_odszyfruj(blob, haslo))
    konto = {POLA_KONTA[k]: v for k, v in surowy.items()}
    konto["zakres"] = konto.get("zakres") or None
    return konto


# --- hasła kont ------------------------------------------------------------------

def haslo_skrot(haslo: str, iteracje: int = 100000) -> str:
    sol = os.urandom(16)
    h = hashlib.pbkdf2_hmac("sha256", haslo.encode(), sol, iteracje, 32)
    return f"pbkdf2-sha256${iteracje}${base64.b64encode(sol).decode()}${base64.b64encode(h).decode()}"


def haslo_sprawdz(haslo: str, skrot: str) -> bool:
    czesci = skrot.split("$")
    if len(czesci) != 4 or czesci[0] != "pbkdf2-sha256":
        return False
    try:
        iteracje = int(czesci[1])
        sol = base64.b64decode(czesci[2], validate=True)
        zapisany = base64.b64decode(czesci[3], validate=True)
        if iteracje <= 0 or len(sol) != 16 or len(zapisany) != 32:
            return False
        h = hashlib.pbkdf2_hmac("sha256", haslo.encode(), sol, iteracje, 32)
    except (ValueError, OverflowError):
        return False
    return hmac.compare_digest(h, zapisany)


def znacznik(skrot: str) -> str:
    """Znacznik sesji: pierwsze 8 B SHA-256 skrótu hasła, format .NET BitConverter (AA-BB-...)."""
    return "-".join(f"{b:02X}" for b in hashlib.sha256(skrot.encode()).digest()[:8])
