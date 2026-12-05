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
docker compose --profile rag up -d --wait --build
```

Usługa `model` pobiera `OLLAMA_MODEL` (domyślnie `qwen2.5:3b`) i model embeddingów przy pierwszym uruchomieniu. Po indeksowaniu backend wysyła krótkie zapytanie rozgrzewające. Ollama utrzymuje model w pamięci, o ile pozwalają na to dostępne zasoby. Bez profilu `rag` strona `/rag` nadal pokazuje znalezione fragmenty ze źródłami i komunikat o niedostępnym modelu.

Możesz ustawić `OLLAMA_MODEL` i `OLLAMA_URL` w `.env`, aby skorzystać z innej instancji Ollama. Port 8081 można zmienić przez `CRM_PORT`.

### API asystenta

Po zalogowaniu w portalu otwórz [Asystent regulaminów](http://127.0.0.1:8081/asystent/). Na demo ten adres prowadzi bezpośrednio do czatu, źródeł i zakładki „Parametry umowy”.

Pliki HTML, CSS i JS w `frontend/asystent/` są montowane w kontenerze nginx. Po edycji wystarczy odświeżyć stronę. Nginx przekazuje żądania `/asystent/api/` do Spring Boot, dzięki czemu portal i asystent używają tej samej sesji.

Użyj sesji zalogowanego użytkownika portalu. Żądanie POST wymaga nagłówka `X-CRM` i `Content-Type: application/json`.

| Żądanie | Wynik |
|---|---|
| `GET /asystent/api/klienci` | Lista widocznych klientów z regulaminami w postaci `[{id,nazwa}]` |
| `GET /asystent/api/fakty?klientId=123` | Osiem parametrów, z wartościami i ich lokalizacją w regulaminie oraz flagą `sprzeczne`. Pusta lista wartości oznacza brak danych o parametrze. |
| `GET /asystent/api/regulamin?klientId=123` | Pełny tekst regulaminu widocznego klienta w postaci `{klientId,klient,tekst}` |
| `POST /asystent/api/pytanie` | JSON `{"pytanie":"Jaki jest czas reakcji?","klientId":123}` z opcjonalnym `klientId` i opcjonalnym `poprzedni: {"klientId":123,"parametr":"NOTICE_PERIOD_MONTHS"}` (kontekst poprzedniego pytania). Odpowiedź to `text/event-stream`. |

Wybór klienta otwiera jego regulamin i historię pytań. Kliknięcie cytatu lub wartości w tabeli przewija regulamin do odpowiedniego zdania i podświetla je.

Zaznaczenie tekstu regulaminu otwiera pole „Zapytaj o zaznaczenie”. Pytanie, cytat i odpowiedź trafiają do czatu. Żądanie POST zawiera wtedy `klientId` i pole `fragment` w postaci `{pozycja,tekst}`. Pozycja jest liczona od 1 w jednostkach UTF-16, a backend porównuje zaznaczenie z aktualnym regulaminem klienta.

Każde zdarzenie SSE zawiera JSON. `kontekst` podaje `klientId`, `klient`, `parametr` i `przeniesione` — co zostało wzięte z poprzedniego pytania (`klient`, `parametr`). Pytanie uzupełniające („A okres wypowiedzenia?”, „A dla Hydronet s.c.?”) korzysta z pola `poprzedni`; serwer nie przechowuje stanu rozmowy, a klient wybrany z listy zawsze ma pierwszeństwo. Po nim przychodzą `zrodla` z numerami cytatów i opcjonalne `fakty` w formacie takim jak w analizie klienta. Kolejne zdarzenia `tekst` zawierają pole `tekst`. Sukces kończy się zdarzeniem `koniec`, a błąd modelu zdarzeniem `blad`. Błędy przed rozpoczęciem strumienia zwracają właściwy status HTTP oraz JSON `{"kod":404,"blad":"…"}`.

Sprawdzenie od zera używa oddzielnego projektu i zachowuje bazę uruchomionego portalu. Polecenie `down -v` usuwa bazę oraz pobrane modele tylko w projekcie `eppka-assistant-test`. Skrypt pomiarowy zakłada pełny import i zapisuje w tym projekcie konta testowe z losowym hasłem.

```sh
docker compose -p eppka-assistant-test --profile rag down -v
CRM_PORT=8084 docker compose -p eppka-assistant-test --profile rag up -d --wait --build
python -m tests.assistant.check_stream --project eppka-assistant-test --url http://127.0.0.1:8084
tests/contract/run.sh --summary
```

Pomiar jakości asystenta (etap E): pytania ze znaną poprawną odpowiedzią — wygenerowane z faktów (103 klientów × parametry × 3 sformułowania) i 15 trudnych pytań napisanych ręcznie. Skrypt sam tworzy i usuwa konta testowe, więc można go uruchomić na działającym portalu; wynik trafia do [`docs/jakosc-rag.md`](docs/jakosc-rag.md) (ostatnio: 2486 z 2487).

```sh
python -m tests.assistant.evaluate --project eppka --url http://127.0.0.1:8081 --markdown docs/jakosc-rag.md
```

### Konto do pokazu

Skrypt tworzy konto z losowym hasłem (wypisuje je raz, w bazie zapisuje tylko skrót PBKDF2). Istniejącego konta nie nadpisuje bez `--reset`. Wystarczy Python 3 i Docker.

```sh
python3 scripts/demo_account.py --login pokaz
```

```sh
python3 scripts/demo_account.py --login pokaz --delete
```

### Windows + GPU

Zaktualizuj sterownik NVIDIA i WSL (`wsl --update`). W Docker Desktop włącz silnik WSL 2 oraz tryb kontenerów linuksowych. Skopiuj do repozytorium `odzyskane/import.sql` z pełnego importu. Plik jest poza repozytorium Git. W PowerShellu uruchom w katalogu repozytorium:

```powershell
$env:OLLAMA_MODEL = "qwen2.5:7b"
docker compose -p eppka-assistant-gpu -f docker-compose.yml -f docker-compose.gpu.yml --profile rag up -d --wait --build
docker compose -p eppka-assistant-gpu -f docker-compose.yml -f docker-compose.gpu.yml --profile rag exec ollama ollama ps
```

Pierwsze uruchomienie pobiera modele i indeksuje regulaminy. Pole `PROCESSOR` w `ollama ps` pokazuje udział GPU. Na RTX 2070 z 8 GB VRAM można zacząć od `qwen2.5:7b`. Jeśli część modelu trafia na CPU, opcja `qwen2.5:3b` zużywa mniej VRAM. Po zainstalowaniu zależności z `migracja/requirements.txt` można zmierzyć czas do pierwszego fragmentu przez `python -m tests.assistant.check_stream --project eppka-assistant-gpu`.

[Wymagania Docker Desktop dla GPU na Windows](https://docs.docker.com/desktop/features/gpu/)
