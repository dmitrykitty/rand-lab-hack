FROM ubuntu:24.04
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends wine wine64 python3 libgnutls30 \
 && rm -rf /var/lib/apt/lists/* \
 && useradd -m core && mkdir -p /pliki /app
COPY legacycore.exe nakladka.py /app/
COPY pliki/ /pliki/
RUN chown -R core /pliki
USER core
ENV WINEPREFIX=/home/core/.wine WINEDEBUG=-all WINEDLLOVERRIDES=mscoree,mshtml=
RUN wineboot -i && wineserver -w
CMD ["python3", "/app/nakladka.py"]
