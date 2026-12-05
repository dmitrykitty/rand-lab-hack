CREATE TABLE klienci (id integer PRIMARY KEY, nazwa text NOT NULL, nip text, email text, telefon text, miasto text, adres text, status text, regulamin text, rodzaj text);
CREATE TABLE kontakty (id integer PRIMARY KEY, klient_id integer NOT NULL REFERENCES klienci, data date, rodzaj text, temat text, tresc text);
CREATE TABLE sprawy (id integer PRIMARY KEY, klient_id integer NOT NULL REFERENCES klienci, tytul text, opis text, status text, priorytet text, termin date);
CREATE TABLE szanse (id integer PRIMARY KEY, klient_id integer NOT NULL REFERENCES klienci, nazwa text, etap text, wartosc numeric(15,2), data_zamkniecia date);
CREATE TABLE zamowienia (id integer PRIMARY KEY, klient_id integer NOT NULL REFERENCES klienci, numer text, data date, pozycje text, wartosc numeric(15,2), status text);
CREATE TABLE konta (login text PRIMARY KEY, nazwa text NOT NULL, rola text NOT NULL, zakres text, skrot_hasla text NOT NULL);
CREATE TABLE zakresy (klient_id integer PRIMARY KEY REFERENCES klienci, zakres text NOT NULL);
CREATE TABLE zalaczniki (id integer PRIMARY KEY, klient_id integer NOT NULL REFERENCES klienci, nazwa_pliku text, rozmiar integer, sha256 char(64), tresc bytea NOT NULL);
