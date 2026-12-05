# EpPKa — RE:ENGINEER 2026

Odzyskanie danych Firebird, import do PostgreSQL, backend zgodny z dostarczonym frontendem i wyszukiwanie w regulaminach. Szczegóły protokołu i formatów danych są w `docs/api.md` i `docs/krypto.md`.

## Pełna baza

Potrzebne są Docker Compose, Python 3.10+ oraz biblioteka kliencka `libfbclient`. Uruchom polecenia z katalogu repozytorium.

```sh
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r migracja/requirements.txt
mkdir -p odzyskane

docker compose -f materialy/baza/docker-compose.yml up -d
python -m migracja.zrzut_firebird odzyskane/zrzut.json
python -m migracja.migruj odzyskane/zrzut.json odzyskane/import.sql
```

Można również odtworzyć bazę lokalnie przez `gbak` i podać ścieżkę do kopii Firebird w `FB_DSN`. `FB_USER` i `FB_PASSWORD` pozwalają zmienić domyślne dane połączenia. Poniższe polecenie sprawdza sumy i zapisuje odzyskane kopie jako `<GUID>.bin`. Oryginalne nazwy i przypisania do klientów są w JSON.

```sh
python -m migracja.zalaczniki odzyskane/zrzut.json --wyjscie odzyskane/pliki
```

Przy pierwszym uruchomieniu utwórz `.env` z kluczem sesji. Jeśli plik już istnieje, zachowaj jego ustawienia i uzupełnij `CRM_SESSION_KEY`.

```sh
test -e .env || (umask 077; python -c 'import secrets; print("CRM_SESSION_KEY=" + secrets.token_hex(32))' > .env)
docker compose up -d --wait --build
docker compose exec -T postgres psql -U crm -d crm -v ON_ERROR_STOP=1 < odzyskane/import.sql
```

Portal jest dostępny na `http://127.0.0.1:8081/`. Import zapisuje osiem tabel w jednej transakcji i oczekuje pustej bazy docelowej. Zrzut, pliki jawne oraz SQL znajdują się w ignorowanym katalogu `odzyskane/`.

| Tabela | Wiersze w pełnym zrzucie |
|---|---:|
| `klienci` | 604 |
| `kontakty` | 1291 |
| `sprawy` | 420 |
| `szanse` | 258 |
| `zamowienia` | 1508 |
| `zalaczniki` | 272 |
| `konta` | 4 |
| `zakresy` | 4 |

## Demo i sprawdzenie API

Stary system demo uruchamia się osobno pod `http://127.0.0.1:8080/`.

```sh
docker compose -f materialy/stary-system/docker-compose.yml up -d
python -m migracja.sprawdz_api http://127.0.0.1:8080 uczestnik
```

Hasło organizatora dla `uczestnik` pasuje do bazy demonstracyjnej. Pełny zestaw ma inny skrót oraz hasło do tego loginu. Do zalogowania w pełnym środowisku wymagane jest hasło odpowiedniego konta z pełnego zestawu. Żeby sprawdzić nowy backend kontem demonstracyjnym, zaimportuj osobny zrzut demo w osobnym projekcie Compose, np. z `-p eppka-demo` i `CRM_PORT=8082`.

Do zrzutu demo podaj połączenie z jego bazą (lub ścieżkę do kopii lokalnej) przez `FB_DSN` oraz użyj odpowiedniej wersji DLL i programu do plików.

```sh
FB_DSN=/sciezka/do/demo.fdb python -m migracja.zrzut_firebird odzyskane/demo.json \
  --dll materialy/stary-system/api/CrmApi.dll
python -m migracja.migruj odzyskane/demo.json odzyskane/demo.sql \
  --pliki materialy/stary-system/core/pliki \
  --legacy-core materialy/stary-system/core/legacycore.exe
CRM_PORT=8082 docker compose -p eppka-demo up -d --wait --build
CRM_PORT=8082 docker compose -p eppka-demo exec -T postgres psql -U crm -d crm -v ON_ERROR_STOP=1 < odzyskane/demo.sql
python -m migracja.sprawdz_api http://127.0.0.1:8082 uczestnik
```

## Wyszukiwanie w regulaminach

Po zalogowaniu otwórz `/rag` na adresie portalu. PostgreSQL wyszukuje fragmenty regulaminów widocznych w zakresie użytkownika. Lokalny model Ollama odpowiada na podstawie tych fragmentów i cytuje ich numery. Źródła zawierają nazwę i identyfikator klienta oraz tekst fragmentu.

```sh
docker compose --profile rag up -d
docker compose --profile rag exec ollama ollama pull qwen2.5:3b
```

Możesz ustawić `OLLAMA_MODEL` i `OLLAMA_URL` w `.env`, aby skorzystać z innej instancji Ollama. Port 8081 można zmienić przez `CRM_PORT`.
