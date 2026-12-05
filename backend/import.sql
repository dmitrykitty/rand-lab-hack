-- Tylko jeden proces uruchamia import dla tej bazy.
SELECT pg_advisory_lock(8001081);

SELECT EXISTS (SELECT 1 FROM klienci)
    OR EXISTS (SELECT 1 FROM kontakty)
    OR EXISTS (SELECT 1 FROM sprawy)
    OR EXISTS (SELECT 1 FROM szanse)
    OR EXISTS (SELECT 1 FROM zamowienia)
    OR EXISTS (SELECT 1 FROM zalaczniki)
    OR EXISTS (SELECT 1 FROM konta)
    OR EXISTS (SELECT 1 FROM zakresy) AS baza_zawiera_dane \gset

\if :baza_zawiera_dane
    \echo Baza zawiera dane. Pomijam import.
\else
    \i /bootstrap/dane.sql
\endif
