FROM python:3.12-slim
WORKDIR /app
COPY backend/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY backend/*.py backend/
COPY migracja/*.py migracja/
USER 1000:1000
CMD ["gunicorn", "--preload", "--bind", "0.0.0.0:9000", "--workers", "2", "--threads", "4", "--timeout", "120", "backend.app:z_konfiguracji()"]
