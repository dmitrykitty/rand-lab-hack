"""Nakladka HTTP wokol legacycore.exe (exec pod Wine). Dostepna tylko w sieci Dockera.
POST /szyfruj/<guid>  (cialo: bajty pliku)  ->  zapisuje /pliki/<guid>.enc
GET /odszyfruj/<guid>                     ->  odszyfrowane bajty /pliki/<guid>.enc"""
import os, re, subprocess, tempfile
from http.server import BaseHTTPRequestHandler, HTTPServer

MAKS = 50 * 1024 * 1024
WZOR = re.compile(r"^/szyfruj/([0-9a-f]{32})$")
WZOR_ODCZYT = re.compile(r"^/odszyfruj/([0-9a-f]{32})$")

class Obsluga(BaseHTTPRequestHandler):
    def odpowiedz(self, kod, tekst):
        t = tekst.encode("utf-8")
        self.send_response(kod)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(t)))
        self.end_headers()
        self.wfile.write(t)

    def uruchom(self, *argumenty):
        try:
            return subprocess.run(["wine", "/app/legacycore.exe"] + list(argumenty), capture_output=True, timeout=120)
        except subprocess.TimeoutExpired:
            return None

    def blad_exe(self, r):
        if r is None:
            return self.odpowiedz(500, "Przekroczony czas")
        self.odpowiedz(500, "legacycore.exe kod %d: %s" % (r.returncode, r.stdout.decode("utf-8", "replace").strip()))

    def do_GET(self):
        if self.path == "/zdrowie":
            return self.odpowiedz(200, "ok")
        m = WZOR_ODCZYT.match(self.path)
        if not m:
            return self.odpowiedz(404, "brak")
        we = "/pliki/%s.enc" % m.group(1)
        if not os.path.isfile(we):
            return self.odpowiedz(404, "Brak pliku")
        with tempfile.TemporaryDirectory() as kat:
            wy = os.path.join(kat, "wyjscie.bin")
            r = self.uruchom("dec", "Z:" + we, "Z:" + wy)
            if r is None or r.returncode != 0:
                return self.blad_exe(r)
            with open(wy, "rb") as f:
                t = f.read()
        self.send_response(200)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Length", str(len(t)))
        self.end_headers()
        self.wfile.write(t)

    def do_POST(self):
        m = WZOR.match(self.path)
        n = int(self.headers.get("Content-Length") or -1)
        if not m or n < 0 or n > MAKS:
            return self.odpowiedz(400, "Nieprawidlowe zadanie")
        with tempfile.TemporaryDirectory() as kat:
            we = os.path.join(kat, "wejscie.bin")
            with open(we, "wb") as f:
                f.write(self.rfile.read(n))
            r = self.uruchom("enc", "Z:" + we, "Z:/pliki/%s.enc" % m.group(1))
        if r is None or r.returncode != 0:
            return self.blad_exe(r)
        self.odpowiedz(200, "ok")

HTTPServer(("0.0.0.0", 9000), Obsluga).serve_forever()
