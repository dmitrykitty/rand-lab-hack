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

Bez lokalnego Pythona (np. na Windows) te same kroki można wykonać w kontenerze podłączonym do sieci bazy Firebird:

```sh
mkdir -p odzyskane
docker run --rm --network stara-baza_default -v "$PWD:/repo" -w /repo \
  -e FB_DSN=firebird/3050:/var/lib/firebird/data/crm.fdb python:3.12-slim bash -c '
    apt-get update -qq && apt-get install -y -qq libfbclient2 >/dev/null &&
    pip install -q -r migracja/requirements.txt &&
    python -m migracja.zrzut_firebird odzyskane/zrzut.json &&
    python -m migracja.zalaczniki odzyskane/zrzut.json &&
    python -m migracja.migruj odzyskane/zrzut.json odzyskane/import.sql'
```

W Git Bash na Windows poprzedź polecenie `MSYS_NO_PATHCONV=1` i użyj `$(pwd -W)` zamiast `$PWD`. Repozytorium wymusza końce linii LF dla `*.sh`, `*.sql` i `*.template` (`.gitattributes`). Przy kopii pobranej wcześniej z `core.autocrlf=true` skrypt `10-odtworz.sh` ma CRLF i Firebird tworzy pustą bazę zamiast odtworzyć `crm.fbk`. Wtedy odśwież pliki (`git rm --cached -r . -q && git reset --hard`) i uruchom bazę od nowa (`down -v`).

Można również odtworzyć bazę lokalnie przez `gbak` i podać ścieżkę do kopii Firebird w `FB_DSN`. `FB_USER` i `FB_PASSWORD` pozwalają zmienić domyślne dane połączenia. Poniższe polecenie sprawdza sumy i zapisuje odzyskane kopie jako `<GUID>.bin`. Oryginalne nazwy i przypisania do klientów są w JSON.

```sh
python -m migracja.zalaczniki odzyskane/zrzut.json --wyjscie odzyskane/pliki
```

Uruchomienie całości:

```sh
docker compose up -d --wait --build
docker compose logs import
```

Portal jest dostępny na `http://127.0.0.1:8081/`. Usługa `import` wczytuje `odzyskane/import.sql` (inną ścieżkę podaje `CRM_IMPORT_SQL`) przed startem backendu. Plik musi istnieć przed `docker compose up`. Import zapisuje osiem tabel w jednej transakcji, a w kolejnych uruchomieniach, gdy baza zawiera już dane, jest pomijany. Import od zera: `docker compose down -v`, potem ponownie `up`. Zrzut, pliki jawne oraz SQL znajdują się w ignorowanym katalogu `odzyskane/`.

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

## Backend (Java)

Backend portalu to aplikacja Spring Boot 3.5 / Java 21: projekt Maven w katalogu `backend/` (`backend/pom.xml`, `backend/src/main/java`, `backend/src/test/java`, `backend/Dockerfile`). `docker compose up` buduje ją w kontenerze (Maven), lokalna Java nie jest potrzebna. Pliki pomocnicze kontenerów (`docker/schema.sql`, `docker/import.sql`, `docker/front.conf.template`) są w `docker/`. Kod jest podzielony według funkcji, nie warstw: `api` (protokół `/api`, ramki AES-GCM kluczem USB), `account` (logowanie, konta, hasła PBKDF2), `client` (klienci i zakresy), `record` (kontakty, sprawy, szanse, zamówienia), `attachment` (pliki), `rag` (wyszukiwanie w regulaminach i indeks), `common` (`CrmException`, `GlobalExceptionHandler`, konfiguracja). W każdym pakiecie warstwy widać po nazwach klas: `…Controller`, `…Service`, `…Repository`. Sesja to standardowa `HttpSession` (30 min, `HttpOnly`, `SameSite=Strict`).

Zgodność z protokołem oryginalnego API sprawdza test kontraktowy: ten sam scenariusz 161 żądań (logowanie, listy, walidacja, uprawnienia, zakresy, konta, załączniki, `/rag`) jest porównywany z odpowiedziami zarejestrowanymi wcześniej z pierwotnej implementacji (`tests/contract/reference.json`: tylko status, `kod` i SHA-256 odpowiedzi, bez danych klientów). Skrypt tworzy osobny projekt Compose `eppka-test` na porcie 8083 z czystą bazą (potrzebny `odzyskane/import.sql` i środowisko `.venv` z migracji):

```sh
tests/contract/run.sh
```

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
CRM_PORT=8082 CRM_IMPORT_SQL=./odzyskane/demo.sql docker compose -p eppka-demo up -d --wait --build
python -m migracja.sprawdz_api http://127.0.0.1:8082 uczestnik
```

## Wyszukiwanie w regulaminach

Po zalogowaniu otwórz `/rag` na adresie portalu. PostgreSQL wyszukuje fragmenty regulaminów widocznych w zakresie użytkownika. Lokalny model Ollama odpowiada na podstawie tych fragmentów i cytuje ich numery. Źródła zawierają nazwę i identyfikator klienta oraz tekst fragmentu.

```sh
docker compose --profile rag up -d
docker compose --profile rag logs -f model
```

Usługa `model` pobiera `OLLAMA_MODEL` (domyślnie `qwen2.5:3b`) przy pierwszym uruchomieniu. Bez profilu `rag` strona `/rag` nadal pokazuje znalezione fragmenty ze źródłami i komunikat o niedostępnym modelu.

Możesz ustawić `OLLAMA_MODEL` i `OLLAMA_URL` w `.env`, aby skorzystać z innej instancji Ollama. Port 8081 można zmienić przez `CRM_PORT`.
