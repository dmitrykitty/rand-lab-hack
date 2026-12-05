# Kontrakt frontendu EpPKa

Frontend wywołuje `POST /api` z `Content-Type: application/json` i `X-CRM: 1`. Treść żądania i odpowiedzi to zaszyfrowana ramka opisana w [krypto.md](krypto.md). Oryginalny frontend dodaje `X-Api-Key`. Ścieżka RPC sprawdza obecność `X-CRM` przy żądaniach POST.

Po odszyfrowaniu żądanie zawiera `op` oraz pola z tabeli. Wynik poprawnie odczytanej ramki przychodzi jako HTTP 200 z wewnętrznym JSON `{"kod":200,"dane":...}` albo `{"kod":404,"blad":"..."}`. Brak `X-CRM` jest błędem HTTP 403, niepoprawna ramka jest HTTP 400, a stary serwer bez klucza USB zwraca HTTP 503.

| `op` | Dodatkowe pola żądania | `dane` po powodzeniu |
|---|---|---|
| `logowanie` | `login`, `haslo` | Konto i ciasteczko sesji |
| `ja` | | Zalogowane konto |
| `wyloguj` | | `null`, usuwa ciasteczko |
| `lista` | `typ`, opcjonalnie `klientId` | Lista rekordów według rosnącego `id` |
| `jeden` | `typ`, `id` | Jeden rekord |
| `dodaj` | `typ`, `dane`, `klientId` dla rekordu podrzędnego | `{"id": liczba}` |
| `zmien` | Jak `dodaj`, dodatkowo `id` | `{"id": liczba}` |
| `usun` | `typ`, `id` | `null` |
| `zalacznikDodaj` | `klientId`, `nazwa`, `tresc` w Base64 | `{"id": liczba}` |
| `zalacznikPobierz` | `klientId`, `id` | `{"nazwa": "...", "tresc": "..."}` z treścią w Base64 |
| `konta` | | Lista kont |
| `kontoDodaj` | `login`, `nazwa`, `rola`, `haslo`, opcjonalnie `zakres` | `null` |
| `kontoZmien` | `login`, `nazwa`, `rola`, opcjonalnie `haslo` | `null` |
| `kontoUsun` | `login` | `null` |

`typ` przyjmuje `klienci`, `kontakty`, `sprawy`, `szanse`, `zamowienia` oraz `zalaczniki` dla `lista`. Rekord ma format `{"id":1,"klientId":null,"dane":{"nazwa":"..."}}`. Dla typów podrzędnych `klientId` jest liczbą, a przy `klienci` ma wartość `null`. Pola `dane` są tekstowe, w tym daty `RRRR-MM-DD`, `wartosc` w zapisie dziesiętnym i rozmiar załącznika. Konto odsyła `login`, `nazwa`, `rola` i `zakres`. Limit pojedynczego przesyłanego pliku wynosi 20 MiB.

## Uprawnienia i sesja

- `uczestnik` jest loginem. Rola tego konta w obu bieżących bazach to `admin` z przypisanym zakresem.
- Uprawnienia odczytu, zapisu i pobierania zależą od `zakresy.klient_id`. Pusty zakres konta obejmuje wszystkich klientów. Niepusty zakres obejmuje powiązania z identycznym `zakresy.zakres`.
- Każde uwierzytelnione konto może odczytywać, dodawać i zmieniać widoczne dane. Usuwanie rekordów wymaga roli `kierownik` albo `admin`. Operacje na kontach wymagają roli `admin`.
- Administrator z zakresem zarządza kontami ze swojego zakresu i przypisuje ten sam zakres nowym kontom. Nowemu klientowi założonemu przez użytkownika z zakresem przypisuje się ten zakres automatycznie.
- `kontoZmien` zachowuje dotychczasowy zakres i skrót hasła, jeśli hasło pominięto. Administrator nie może usunąć własnego konta ani zmienić własnej roli administratora. Ochrona ostatniego administratora działa w każdym zakresie oddzielnie.
- Stara sesja używa `crm_sesja`, a nowa `crm_sesja_nowa`, z `HttpOnly`, `SameSite=Strict`, 30 minutami ważności i przedłużaniem przy aktywności. Zmiana roli, zakresu lub hasła wymaga ponownego zalogowania. Front przekazuje ciasteczko automatycznie.

Kody wewnętrzne to m.in. `400` dla nieprawidłowej operacji lub pól, `401` dla braku sesji i błędnego logowania, `403` dla braku uprawnień, `404` dla braku widocznego rekordu, `502` przy błędzie odczytu lub integralności pliku oraz `500` przy błędzie serwera.
