# Plan — RE:ENGINEER / Hackathon 2026 (EpPKa)

## Cel

Zastąpić stary CRM nowym stosem tak, żeby **niezmieniony front** (`materialy/front/www`) działał na **naszym backendzie + PostgreSQL**, z kompletem odzyskanych danych, oraz dodać **wyszukiwarkę RAG** po regulaminach.

## Oczekiwany wynik (definition of done)

- [x] PostgreSQL wypełniony wg `materialy/schemat.sql` **pełnymi danymi z `materialy/baza/`** (nie z demo) — wszystkie 8 tabel.
- [x] `konta`: loginy, nazwy, role, zakresy i **oryginalne skróty haseł** (bez łamania).
- [x] `zalaczniki`: wszystkie 272 pliki odszyfrowane, `tresc` jako `bytea`, poprawne `rozmiar` i `sha256`, przypisane do klientów.
- [x] Nowy backend: front działa jak stary — logowanie istniejącymi kontami, listy/szczegóły, załączniki, filtrowanie wg ról i zakresów.
- [ ] RAG: pytania w języku naturalnym o regulaminy (`klienci.regulamin`) → odpowiedź + źródła (klient). _(wyszukiwanie fragmentów i źródła sprawdzone 2026-12-05; odpowiedź Ollama nie testowana)_
- [x] Całość: `docker compose up` + skrypt migracji + README z instrukcją.

## Co już wiemy

| Fakt | Skąd | Znaczenie |
|---|---|---|
| Front woła tylko **jeden adres `/api`** (`location = /api`) | `front/nginx.conf.template` | API w stylu RPC — jedna ścieżka, akcja w treści żądania |
| „Szyfrowanie w przeglądarce działa tylko na localhost/HTTPS” | `front/docker-compose.yml` | `portal.js` używa WebCrypto → backend musi odtworzyć **ten sam protokół kryptograficzny** |
| `portal.js` mocno zobfuskowany (javascript-obfuscator, stringi RC4) | `front/www/portal.js` | Kontrakt łatwiej odczytać z `CrmApi.dll` i ruchu sieciowego |
| `klucz.bin` = **Ascii85 → 32 bajty** (klucz AES-256) | `klucz-usb/klucz.bin` | Stare API montuje go jako `/usb` — klucz do szyfrowania danych |
| `CrmApi.dll` (.NET 5) używa `AesGcm`, `HMACSHA256`, `Rfc2898DeriveBytes`, SHA1/SHA256, cookie auth | `strings` na DLL | Pola w bazie prawdopodobnie AES-GCM; hasła prawdopodobnie PBKDF2 |
| `CrmApi.dll` jest czytelny (klasy `Dane`, `Klient`, `Plik`) | `strings` na DLL | Dekompilacja ILSpy/dnSpy powinna dać prawie pełny kod |
| `legacycore.exe enc|dec <wej> <wyj>` pod Wine | `stary-system/core/nakladka.py` | Załączniki można odszyfrować **bez RE** — pętla po plikach |
| Dwa buildy `legacycore.exe` (198 656 B w `legacy-core/`, 199 168 B w `stary-system/core/`) | rozmiary plików | Sprawdzić, który odszyfrowuje pliki z `materialy/pliki/` |
| Demo ma małą bazę (`stary-system/dane/crm.fbk`, 17 KB) i 3 pliki | `stary-system/` | Do podglądu protokołu, nie do migracji |
| Pełna baza: Firebird 3, `127.0.0.1:3050`, `SYSDBA / stara-baza` | `baza/docker-compose.yml` | Źródło migracji |

## Podział na 4 osoby

### Osoba 1 — RE starego API (właściciel kontraktu)
1. `cd materialy/stary-system && docker compose up -d` → http://127.0.0.1:8080, login `uczestnik` (hasło od organizatora).
2. Nagrać ruch w DevTools (HAR) dla każdej funkcji frontu.
3. Zdekompilować `crm-api/CrmApi.dll` (ILSpy / `ilspycmd` / dnSpy).
4. Spisać w `docs/api.md`: listę akcji `/api`, request/response, sesję/cookie, kryptografię przeglądarka↔serwer, błędy.
5. Spisać w `docs/krypto.md` i zaimplementować w `migracja/krypto.py`: szyfrowanie pól w bazie (klucz z `klucz.bin`), format skrótów haseł + weryfikację, reguły ról i zakresów.
6. Potem: wsparcie osoby 4 przy kryptografii protokołu.

### Osoba 2 — baza i migracja
1. `cd materialy/baza && docker compose up -d` → Firebird na `127.0.0.1:3050`.
2. Zrzucić schemat Firebird (tabele, kolumny, które pola wyglądają na zaszyfrowane), porównać z `schemat.sql`.
3. Napisać `migracja/migruj.py` (Firebird → Postgres), na razie bez deszyfrowania; podpiąć `krypto.py` od osoby 1, gdy będzie gotowe.
4. Migracja `konta` i `zakresy` (skróty haseł 1:1).
5. Raport kontrolny: liczby wierszy źródło vs cel, braki, rekordy z błędami deszyfrowania.

### Osoba 3 — załączniki, potem RAG
1. Odszyfrować `materialy/pliki/*.enc` przez `wine legacycore.exe dec` (skrypt w `zalaczniki/`); sprawdzić oba buildy exe.
2. Rozpoznać typy plików (PDF/DOCX/…), znaleźć w bazie mapowanie GUID → klient / nazwa pliku.
3. Załadować do `zalaczniki` (`rozmiar`, `sha256`, `tresc`).
4. RAG: ekstrakcja tekstu regulaminów → chunking → embeddingi (pgvector) → endpoint wyszukiwania z odpowiedzią i źródłami.
5. Opcjonalnie: RE `legacycore.exe` w Ghidrze → natywny deszyfrator (jeśli organizatorzy tego wymagają).

### Osoba 4 — nowy backend i infrastruktura
1. Od razu: `docker-compose.yml` w roocie (Postgres + pgvector + backend + front z `materialy/front`), `schemat.sql` jako init.
2. Szkielet backendu na porcie 9000, podpięty do frontu przez `BACKEND_URL`.
3. Implementacja akcji z `docs/api.md`: logowanie (weryfikacja starych skrótów), sesja, listy/szczegóły, załączniki, filtrowanie wg zakresów.
4. Integracja endpointu RAG od osoby 3.
5. README: jak uruchomić całość od zera.

## Zależności

```
Osoba 1 (spec + krypto.py) ──► Osoba 2 (deszyfrowanie pól)
                          └──► Osoba 4 (implementacja akcji + protokół)
Osoba 2 (dane w Postgres) ──► Osoba 3 (RAG na regulaminach), Osoba 4 (testy na prawdziwych danych)
Osoba 3 (załączniki)      ──► Osoba 4 (pobieranie plików)
```

Bez czekania od pierwszej minuty: Firebird + przegląd schematu (2), odszyfrowanie plików przez Wine (3), szkielet backendu i compose (4).

## Punkty kontrolne

| Kiedy | Co ma działać |
|---|---|
| **+1 h** | Wszystkie trzy compose'y stoją (demo, baza, szkielet nowego). Wiemy, które pola są zaszyfrowane. |
| **+3 h** | `docs/api.md` (lista akcji), `krypto.py` deszyfruje przykładowe pola, załączniki odszyfrowane, front ładuje się na nowym backendzie. |
| **+6 h** | Pełna migracja do Postgresa z raportem. Logowanie i podstawowe widoki działają na nowym backendzie. |
| **+9 h** | Wszystkie akcje frontu + zakresy, załączniki w bazie, pierwsza wersja RAG. |
| **Koniec −2 h** | Freeze funkcji: testy od zera (`down -v` → `up` → migracja), README, demo / prezentacja. |

## Struktura repo (propozycja)

```
materialy/          # materiały od organizatorów (tylko do odczytu)
docs/               # api.md, krypto.md, notatki z RE
migracja/           # migruj.py, krypto.py, raport
zalaczniki/         # skrypt deszyfrowania plików
backend/            # nowy backend (Java / Spring Boot, projekt Maven)
rag/                # indeksowanie i wyszukiwanie
docker-compose.yml  # cały nowy system
```

## Pytania do organizatorów

- Kryteria oceny i forma oddania (demo, repo, prezentacja)?
- Hasło do konta `uczestnik`.
- Gdzie ma być interfejs RAG — przez istniejącą funkcję frontu czy osobny UI / endpoint?
- Czy deszyfrowanie załączników przez oryginalny `legacycore.exe` jest dozwolone, czy wymagana jest własna implementacja?
- Jakie LLM / embeddingi wolno użyć (lokalne vs API)?
