# Formaty kryptograficzne EpPKa

Macierz wersji obejmuje `materialy/crm-api/CrmApi.dll` i `materialy/legacy-core/legacycore.exe` dla pełnego zestawu oraz ich odpowiedniki pod `materialy/stary-system/` dla demo. Kod dobiera parametry po SHA‑256 binarki.

| Format | Układ i algorytm |
|---|---|
| Klucz USB | `klucz.bin` zawiera 40 znaków Ascii85 dekodujących się do 32 bajtów |
| `/api` | JSON `{"iv":"Base64(nonce)","d":"Base64(szyfrogram ‖ tag)"}`. AES‑256‑GCM, nonce 12 B, tag 16 B, AAD puste |
| Firebird `B` | `sól 16 B ‖ IV 16 B ‖ szyfrogram ‖ HMAC 32 B`. PBKDF2‑HMAC‑SHA1 z 10 000 iteracji daje 64 B. Pierwsze 32 B służą do AES‑256‑CBC/PKCS#7, ostatnie do HMAC‑SHA256 liczonego z nagłówka i szyfrogramu |
| Konto Firebird `T7` | Ten sam format `B`. Pola `a`–`e` to `login`, `nazwa`, `rola`, `zakres`, `skrot_hasla`. Skrót `pbkdf2-sha256$iteracje$Base64(sól)$Base64(skrót)`, sól 16 B, skrót 32 B |
| Załącznik `.enc` | `LGC1 ‖ sól 16 B ‖ IV 16 B ‖ szyfrogram ‖ HMAC 32 B`. PBKDF2‑HMAC‑SHA256 z 100 000 iteracji daje 64 B dla AES‑256‑CBC/PKCS#7 i HMAC‑SHA256 w tej samej kolejności |

Parametr rekordów pochodzi z tablicy napisów odpowiedniej `CrmApi.dll`. Parametr `LGC1` powstaje z fragmentów danych w odpowiednim `legacycore.exe`. Program sprawdza HMAC przed deszyfrowaniem i porównuje rozmiar oraz SHA‑256 otrzymanej treści z odszyfrowanymi polami w `T2`. Do złączenia metadanych z plikiem służy `T2.X` z identyfikatorem GUID. `T8` przechowuje przypisania zakresów i nie ma szyfrowanej kolumny `B`.

| Tabela Firebird | Tabela PostgreSQL | Powiązanie |
|---|---|---|
| `T1` | `sprawy` | `K` → `id`, `R` → `klient_id` |
| `T2` | `zalaczniki` | `K`, `R`, `X` → plik wejściowy |
| `T3` | `klienci` | `K` → `id` |
| `T4` | `szanse` | `K`, `R` |
| `T5` | `kontakty` | `K`, `R` |
| `T6` | `zamowienia` | `K`, `R` |
| `T7` | `konta` | Kluczem docelowym jest `login` z rekordu |
| `T8` | `zakresy` | `K` → `klient_id`, `Z` → `zakres` |

Pełny bieżący zestaw zawiera 272 zgodne pliki, łącznie 8 941 003 bajty treści jawnej. Demo zawiera 3 zgodne pliki i własną bazę kont. Import przechowuje zweryfikowaną treść w `bytea` oraz zachowuje skróty haseł z bazy źródłowej.
