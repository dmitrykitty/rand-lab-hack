#!/usr/bin/env bash
# Recreates the stack with a freshly imported database and checks the /api contract against reference.json.
# Usage: tests/contract/run.sh [--summary]      (needs odzyskane/import.sql and the migration venv)
set -euo pipefail
cd "$(dirname "$0")/../.."

PROJECT=${PROJECT:-eppka-test}
PORT=${PORT:-8083}

docker compose -p "$PROJECT" down -v --remove-orphans >/dev/null 2>&1 || true
CRM_PORT=$PORT docker compose -p "$PROJECT" up -d --wait --build >/dev/null 2>&1

python -m tests.contract.check_contract --url "http://127.0.0.1:$PORT" --project "$PROJECT" "$@"
