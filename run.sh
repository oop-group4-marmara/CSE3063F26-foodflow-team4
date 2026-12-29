#!/bin/bash
set -e
cd "$(dirname "$0")"

if [ ! -d .venv ]; then
    python3 -m venv .venv
    .venv/bin/python -m pip install -r requirements.txt
fi

.venv/bin/python -m uvicorn foodflow_catalog.main:app --port 8001 --log-level warning &
.venv/bin/python -m uvicorn foodflow_ordering.main:app --port 8002 --log-level warning &
.venv/bin/python -m uvicorn foodflow_delivery.main:app --port 8003 --log-level warning &
trap 'kill $(jobs -p) 2>/dev/null' EXIT

sleep 5
.venv/bin/python -m foodflow_client.main
