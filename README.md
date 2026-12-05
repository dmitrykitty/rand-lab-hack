# EpPKa — odzyskany CRM i asystent regulaminów

Projekt zespołu na hackathon **RE:ENGINEER 2026**: odzyskaliśmy zaszyfrowane dane starego systemu CRM, przenieśliśmy je do PostgreSQL, napisaliśmy nowy backend pod niezmieniony frontend i dodaliśmy asystenta, który analizuje regulaminy klientów.

**Spis treści:** [Zadanie](#zadanie) · [Rozwiązanie w skrócie](#rozwiązanie-w-skrócie) · [Wyniki](#wyniki-w-liczbach) · [Szczegóły](#szczegóły-rozwiązania) · [Dlaczego my](#dlaczego-nasze-rozwiązanie) · [Architektura](#architektura) · [Technologie](#technologie) · [Kompromisy](#kompromisy) · [Szybki start](#szybki-start) · [Uruchomienie i szczegóły](#uruchomienie-i-szczegóły)

## Zadanie

Firma korzysta z „Epickiego Portalu Klienta” (EpPKa). System nadal działa, ale jego autorzy są nieosiągalni, nikt nie ma kodu źródłowego, a rekordy, konta użytkowników i załączniki są zaszyfrowane.

**Co dostaliśmy:** kopię bazy Firebird (`crm.fdb`, `crm.fbk`), katalog zaszyfrowanych załączników, stary backend (`crm-api/`), program szyfrujący pliki (`legacy-core/`), statyczny frontend portalu, wersję demonstracyjną starego systemu z jednym kontem (`uczestnik`, widzi tylko część danych) i docelowy schemat PostgreSQL (`schemat.sql`). Wszystko leży w `materialy/`.

**Co trzeba było zrobić:**

1. odzyskać wszystkie dane, w tym konta użytkowników (loginy, role, zakresy dostępu, skróty haseł) i załączniki;
2. przenieść odzyskane dane do nowej bazy zgodnie ze schematem;
3. napisać nowy backend zgodny z istniejącym frontendem;
4. zbudować wyszukiwarkę opartą na RAG do analizy regulaminów przechowywanych w systemie.

**Ograniczenia:** frontendu nie wolno modyfikować; skrótów haseł nie trzeba łamać, wystarczy je przenieść; wszystkie dane w zadaniu są fikcyjne.

## Rozwiązanie w skrócie

| Część zadania | Co zrobiliśmy | Jak to sprawdziliśmy |
|---|---|---|
| 1. Odzyskanie danych | Odtworzyliśmy szyfrowanie wierszy (AES-256-CBC + HMAC) i załączników (kontener `LGC1`); klucze wyciągamy z `CrmApi.dll` i `legacycore.exe` | 0 błędów HMAC, 272/272 pliki zgodne z SHA-256, dwa niezależne przebiegi identyczne co do bajtu |
| 2. Migracja | Skrypty Python generują jeden `import.sql` zgodny z `schemat.sql`, import w jednej transakcji | Liczby wierszy zgodne we wszystkich 8 tabelach (4361 wierszy) |
| 3. Backend | Spring Boot 3.5 / Java 21: szyfrowany protokół `/api`, sesje, role, zakresy, załączniki; frontend bez zmian | Test kontraktowy: 161/161 odpowiedzi takich jak w starym systemie |
| 4. RAG | Asystent `/asystent/`: odpowiedzi z faktów, mapa sprzeczności, pytania otwarte z cytatami (lokalny model), pytania uzupełniające i o paragraf | Pomiar jakości: 2491 z 2492 pytań o znanej odpowiedzi |

Najważniejsze odkrycie: **każdy ze 103 regulaminów przeczy sam sobie** — ten sam parametr umowy (np. termin reklamacji) występuje w nim z kilkoma różnymi wartościami. Zwykły RAG wybrałby jedną z nich i odpowiedział pewnym tonem. Nasz asystent pokazuje wszystkie, zaznacza je w treści regulaminu i mówi wprost, że wartość trzeba ustalić z klientem.

![Asystent regulaminów: odpowiedź z faktów, tabela wartości i zaznaczone miejsca w regulaminie](docs/img/02-fakty-sprzecznosci.png)

## Wyniki w liczbach

| Co | Wynik |
|---|---|
| Odszyfrowane wiersze bazy | **4361 / 4361**, 0 błędów HMAC |
| Odzyskane załączniki | **272 / 272**, każdy zgodny z SHA-256 z bazy |
| Zgodność nowego backendu z oryginalnym API | **161 / 161** odpowiedzi identycznych z zarejestrowanymi w starym systemie |
| Jakość asystenta (pytania ze znaną odpowiedzią) | **2491 / 2492** ([raport](docs/jakosc-rag.md)) |
| Przeanalizowane regulaminy | **103** regulaminy, 16 519 zdań, 8 parametrów umowy |
| Wykryte sprzeczności | **617 z 824** par „klient × parametr” ma w regulaminie kilka różnych wartości (do 18) |
| Odpowiedź o parametr umowy | **< 0,1 s**, bez modelu językowego |
| Odpowiedź na pytanie otwarte | 5–15 s na CPU, strumieniowo, z cytatami |

## Szczegóły rozwiązania

**1. Odzyskanie danych.** Tabele Firebird nazywają się `T1`…`T8`, a treść wierszy to jeden zaszyfrowany BLOB (AES-256-CBC + HMAC-SHA256, klucze z PBKDF2). Hasło do wierszy wyciągnęliśmy z zamaskowanej tabeli napisów w `CrmApi.dll`, hasło do załączników (kontener `LGC1`) składa się z kawałków w `legacycore.exe`. Znaczenie pól `a`, `b`, `c`… ustaliliśmy po zawartości i schemacie CRM. Całą drogę, z dowodami, opisuje [`docs/kak-my-dostali-dannye.md`](docs/kak-my-dostali-dannye.md); format szyfrowania — [`docs/krypto.md`](docs/krypto.md).

**2. Migracja.** Skrypty w `migracja/` robią zrzut z Firebird, odszyfrowują wiersze i pliki, sprawdzają sumy i generują jeden `import.sql` zgodny z `schemat.sql`. Import idzie w jednej transakcji, a dwa niezależne przebiegi dały bajtowo ten sam wynik.

**3. Backend zgodny z frontendem.** Spring Boot 3.5 / Java 21 obsługuje szyfrowany protokół `/api` (ramki AES-GCM kluczem z „klucza USB”), sesje, role i zakresy widoczności, załączniki. Dostarczony frontend (`materialy/front/`) jest montowany w nginx tylko do odczytu i nie jest zmieniony ani o bajt. Zgodność pilnuje test kontraktowy: 161 żądań porównywanych z odpowiedziami pierwotnej implementacji.

**4. Asystent regulaminów (RAG).** Osobna strona `/asystent/` (portal zostaje nietknięty), dostępna z tą samą sesją:

- **Odpowiedzi z faktów.** Pytanie o parametr umowy (termin reklamacji, okres wypowiedzenia, czas reakcji, płatność, rabat, limit odpowiedzialności…) dostaje natychmiastową odpowiedź z wartości wyciągniętych z regulaminu, ze wszystkimi miejscami, w których regulamin o tym mówi.
- **Mapa sprzeczności.** Jeśli regulamin podaje kilka wartości, asystent nie wybiera jednej „na oko”: pokazuje wszystkie, zaznacza je w treści i pozwala przechodzić między nimi (‹ 1 / 6 ›).
- **Pytania otwarte.** „Kto rozstrzyga spory?”, „Gdzie wykonywane są prace?” — wyszukiwanie hybrydowe znajduje zdania, a lokalny model odpowiada wyłącznie na ich podstawie i cytuje je jako [1], [2]. Kliknięcie cytatu przewija regulamin do zdania.
- **Pytania uzupełniające.** „A okres wypowiedzenia?”, „A dla Pensjonatu Jakubowski?” — asystent przenosi klienta albo temat z poprzedniego pytania i pisze, co przeniósł.
- **Uczciwe „nie wiem”.** Gdy nic w regulaminach nie pasuje, odpowiada od razu „Nie znalazłem…”, zamiast zgadywać. Przy słabym dopasowaniu ostrzega, a przy każdym źródle pokazuje jego trafność.
- **Pytania o paragraf i punkt.** „W 7 paragrafie znajdź siedzibę zamawiającego”, „Jaki jest czas reakcji w § 7 pkt 3?”, „Co jest w paragrafie dziewiątym?” — asystent rozumie numer, punkt i liczebnik, szuka tylko w tym miejscu, a pytanie o samą treść miejsca dostaje dosłowną listę zapisów, bez modelu.
- **Tylko użyte źródła.** Pod odpowiedzią modelu widać fragmenty, na które się powołała; pozostałe znalezione zdania są o jedno kliknięcie dalej.
- **Pytanie o zaznaczenie.** Zaznacz fragment regulaminu i zapytaj o niego.
- **Zakresy widoczności.** Pracownik widzi i przeszukuje tylko regulaminy swoich klientów; filtr jest w samym zapytaniu SQL, także dla wyszukiwania wektorowego.

| | |
|---|---|
| ![Pytania uzupełniające: klient przeniesiony z poprzedniego pytania](docs/img/03-pytania-uzupelniajace.png) | ![Odpowiedź modelu z cytatem i zaznaczonym zdaniem](docs/img/04-odpowiedz-modelu.png) |
| Pytanie uzupełniające: klient z poprzedniego pytania, 11 sprzecznych wartości | Pytanie otwarte: odpowiedź modelu z cytatem [1] i podświetlonym zdaniem |
| ![Parametry umowy klienta](docs/img/05-parametry-umowy.png) | ![Portal klienta na nowym backendzie](docs/img/01-portal.png) |
| „Parametry umowy”: 6 z 8 parametrów niespójnych, każde miejsce klikalne | Dostarczony portal, bez zmian, na naszym backendzie i odzyskanych danych |

## Dlaczego nasze rozwiązanie

- **Znaleźliśmy to, czego zwykły RAG nie zauważy.** Każdy z 103 regulaminów przeczy sam sobie: ten sam termin reklamacji występuje w nim z 6 różnymi wartościami. Typowy czat z modelem wybierze jedną z nich i odpowie pewnym tonem. Nasz asystent pokazuje wszystkie, ze wskazaniem paragrafu, i mówi wprost, że trzeba to wyjaśnić z klientem.
- **Każdą odpowiedź da się sprawdzić jednym kliknięciem.** Cytat albo wartość w tabeli przewija regulamin do konkretnego zdania i je podświetla.
- **Dane nie opuszczają serwera.** Model językowy i model embeddingów działają lokalnie w Ollama, bez kluczy API i bez chmury. Całość startuje jednym `docker compose up` i działa na zwykłym CPU.
- **Szybko tam, gdzie to ważne.** Pytania o parametry umowy nie dotykają modelu językowego i odpowiadają w ułamku sekundy; model jest używany tylko do pytań otwartych i odpowiada strumieniowo.
- **Jakość jest zmierzona, nie „na oko”.** 2472 pytania wygenerowane z faktów i 20 trudnych pytań napisanych ręcznie (literówki, odmiana nazw, pytania o paragraf i punkt, pytania poza tematem, prompt injection, klient spoza zakresu): 2491 z 2492 poprawnych. Jedyny błąd jest opisany w raporcie.
- **Zgodność potwierdzona testem, nie deklaracją.** 161 żądań porównanych z odpowiedziami oryginalnego systemu, frontend bez zmian.
- **Zwykły, czytelny kod.** Standardowe startery Spring Boot, pakiety według funkcji (`api`, `account`, `client`, `record`, `attachment`, `rag`), testy jednostkowe, migracje Flyway. Każdy krok projektu jest opisany w [`docs/obyasneniya.md`](docs/obyasneniya.md).

## Architektura

```mermaid
flowchart LR
    Backup["Kopia Firebird<br/>+ pliki .enc"] -->|migracja/*.py<br/>odszyfrowanie, sumy| SQL["import.sql"]
    SQL --> PG[("PostgreSQL 17<br/>+ pgvector")]
    Browser["Przeglądarka"] --> Nginx["nginx<br/>portal bez zmian<br/>+ /asystent/"]
    Nginx -->|/api, ramki AES-GCM| Backend["Spring Boot 3.5<br/>Java 21"]
    Nginx -->|/asystent/api, SSE| Backend
    Backend --> PG
    Backend -->|embeddingi bge-m3<br/>odpowiedzi qwen2.5:3b| Ollama["Ollama<br/>(lokalnie)"]
```

Jak asystent odpowiada na pytanie:

```mermaid
flowchart TD
    Q["Pytanie"] --> A["QuestionAnalyzer:<br/>klient (z listy, z nazwy w pytaniu albo z poprzedniego pytania)<br/>i parametr umowy"]
    A -->|klient i parametr znane| F["Fakty z regulaminu:<br/>wszystkie wartości i miejsca,<br/>sprzeczności — bez modelu, &lt; 0,1 s"]
    A -->|parametr bez klienta| H["Podpowiedź: wskaż klienta<br/>(każdy ma inne wartości)"]
    A -->|pytanie otwarte| S["Wyszukiwanie hybrydowe<br/>pgvector + pełnotekstowe, RRF,<br/>filtr zakresu w SQL"]
    S -->|podobieństwo &lt; 0,45| N["„Nie znalazłem…” — bez modelu"]
    S -->|są pasujące zdania| L["Model lokalny odpowiada tylko<br/>z fragmentów, cytuje [1], [2]"]
```

Indeks regulaminów budowany jest przy starcie: regulamin dzielony jest na zdania z paragrafem i punktem, dla każdego zdania liczony jest embedding (bge-m3), a wartości ośmiu parametrów umowy wyciągane są do tabeli `contract_fact`. Zmiana regulaminu w CRM przebudowuje indeks tego klienta.

## Technologie

| Warstwa | Technologia | Po co |
|---|---|---|
| Odzyskanie i migracja | Python 3, `cryptography`, `firebird-driver`, Firebird 3 w Dockerze | Zrzut starej bazy, odszyfrowanie wierszy i plików, generowanie `import.sql` |
| Backend | Java 21, Spring Boot 3.5 (Web, Data JPA, Validation, Actuator, Thymeleaf), Lombok | Protokół `/api`, sesje, role, zakresy, załączniki, asystent |
| Baza | PostgreSQL 17, pgvector 0.8.7, `pg_trgm`, pełnotekstowe `tsvector`, Flyway | Dane CRM, indeks zdań z wektorami, rozpoznawanie nazw klientów, migracje schematu |
| RAG | Spring AI 1.1 (ChatClient, EmbeddingModel), Ollama: `qwen2.5:3b` + `bge-m3` | Odpowiedzi strumieniowe z cytatami, wielojęzyczne embeddingi dobre dla polskiego |
| Frontend | dostarczony `materialy/front/` bez zmian; asystent: czysty HTML/CSS/JS, SSE | Brak kroku budowania, ta sama sesja co portal |
| Infrastruktura | Docker Compose, nginx 1.29 | Jedno polecenie uruchamia całość; profil `rag` dodaje modele; opcjonalnie GPU |
| Testy | JUnit 5, Mockito, MockMvc; test kontraktowy i pomiar jakości w Pythonie | Zgodność z oryginałem, regresje asystenta |

## Kompromisy

| Decyzja | Dlaczego | Koszt |
|---|---|---|
| Lokalny model (Ollama, `qwen2.5:3b`) zamiast API w chmurze | Regulaminy klientów nie wychodzą poza serwer, brak kluczy i opłat, działa offline | Na CPU pytanie otwarte trwa 5–15 s. Łagodzimy to strumieniowaniem i tym, że pytania o parametry w ogóle nie idą do modelu. Na GPU wystarczy podmienić model (`docker-compose.gpu.yml`). |
| Fakty wyciągane wzorcami zamiast przez model | Deterministycznie, natychmiast, 100 % na zestawie testowym; sprzeczności widać na tabeli, a nie w „opinii” modelu | Działa, bo regulaminy powstały z jednego szablonu. Nowe sformułowanie w regulaminie wymaga dopisania wzorca. |
| Wyszukiwanie hybrydowe w PostgreSQL zamiast osobnej bazy wektorowej | Jedna baza, jedna transakcja; filtr zakresu widoczności w tym samym zapytaniu co podobieństwo wektorowe | Brak rerankera; jakość opiera się na RRF i progach podobieństwa. |
| Fragment = jedno zdanie | Precyzyjne cytaty i podświetlanie dokładnie tego zdania | Mniej kontekstu w jednym fragmencie; łagodzimy to, podając modelowi do 6 zdań. |
| Progi podobieństwa (0,45 „nie znalazłem”, 0,50 ostrzeżenie) | Pytania poza tematem nie zajmują modelu i nie dostają zmyślonej odpowiedzi | Podobieństwo nie odróżnia „odpowiedź jest” od „blisko tematu”: pytanie o pogodę w Krakowie trafia do modelu, bo „Kraków” jest w regulaminach (model wtedy odpowiada, że nie wie). |
| Pytania uzupełniające bez stanu na serwerze (strona odsyła poprzedni kontekst) | Serwer bez pamięci rozmów, prosty i skalowalny; nie da się podejrzeć cudzej rozmowy | Przenoszony jest tylko klient i temat, nie cała historia rozmowy. |
| Analiza pytania regułami (rdzenie słów, `word_similarity`) zamiast klasyfikatora | Natychmiast, w pełni testowalne, odporne na odmianę nazw i literówki | Ograniczony słownik synonimów; nowe sposoby pytania trzeba dopisać (pomiar je wyłapuje). |
| Asystent jako osobna strona `/asystent/` | Regulamin zadania zabrania zmian w dostarczonym frontendzie | Druga strona zamiast okna w portalu; łączy je wspólna sesja i link powrotny. |

## Szybki start

```sh
docker compose --profile rag up -d --wait --build
```

Potrzebny jest `odzyskane/import.sql` (patrz [Pełna baza](#pełna-baza)). Portal: `http://127.0.0.1:8081/`, asystent: `http://127.0.0.1:8081/asystent/`. Pierwsze uruchomienie pobiera modele i indeksuje regulaminy. Konto do pokazu tworzy `python3 scripts/demo_account.py` (patrz [Konto do pokazu](#konto-do-pokazu)).

## Dokumentacja

| Plik | Zawartość |
|---|---|
| [`docs/kak-my-dostali-dannye.md`](docs/kak-my-dostali-dannye.md) | Jak odzyskaliśmy dane i pliki, krok po kroku, z dowodami (RU) |
| [`docs/obyasneniya.md`](docs/obyasneniya.md) | Dziennik projektu: co, dlaczego i jak sprawdzone (RU) |
| [`docs/plan-rag.md`](docs/plan-rag.md) | Plan i etapy asystenta (RU) |
| [`docs/jakosc-rag.md`](docs/jakosc-rag.md) | Raport z pomiaru jakości asystenta |
| [`docs/api.md`](docs/api.md), [`docs/krypto.md`](docs/krypto.md) | Protokół API i format szyfrowania |

Zrzuty ekranu w `docs/img/` odtwarza `scripts/screenshots.mjs` (instrukcja w nagłówku pliku).

---

# Uruchomienie i szczegóły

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

Każde zdarzenie SSE zawiera JSON. `kontekst` podaje `klientId`, `klient`, `parametr`, `miejsce` (paragraf i punkt wskazany w pytaniu, np. `§ 7 pkt 2`) i `przeniesione` — co zostało wzięte z poprzedniego pytania (`klient`, `parametr`). Pytanie uzupełniające („A okres wypowiedzenia?”, „A dla Hydronet s.c.?”) korzysta z pola `poprzedni`; serwer nie przechowuje stanu rozmowy, a klient wybrany z listy zawsze ma pierwszeństwo. Po nim przychodzą `zrodla` z numerami cytatów i opcjonalne `fakty` w formacie takim jak w analizie klienta. Kolejne zdarzenia `tekst` zawierają pole `tekst`. Sukces kończy się zdarzeniem `koniec`, a błąd modelu zdarzeniem `blad`. Błędy przed rozpoczęciem strumienia zwracają właściwy status HTTP oraz JSON `{"kod":404,"blad":"…"}`.

Sprawdzenie od zera używa oddzielnego projektu i zachowuje bazę uruchomionego portalu. Polecenie `down -v` usuwa bazę oraz pobrane modele tylko w projekcie `eppka-assistant-test`. Skrypt pomiarowy zakłada pełny import i zapisuje w tym projekcie konta testowe z losowym hasłem.

```sh
docker compose -p eppka-assistant-test --profile rag down -v
CRM_PORT=8084 docker compose -p eppka-assistant-test --profile rag up -d --wait --build
python -m tests.assistant.check_stream --project eppka-assistant-test --url http://127.0.0.1:8084
tests/contract/run.sh --summary
```

Pomiar jakości asystenta (etap E): pytania ze znaną poprawną odpowiedzią — wygenerowane z faktów (103 klientów × parametry × 3 sformułowania) i 20 trudnych pytań napisanych ręcznie. Skrypt sam tworzy i usuwa konta testowe, więc można go uruchomić na działającym portalu; wynik trafia do [`docs/jakosc-rag.md`](docs/jakosc-rag.md) (ostatnio: 2491 z 2492).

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
