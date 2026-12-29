# FoodFlow - CSE3063F26 Team 4

FoodFlow is a microservice-based food ordering system built as the CSE3063 (Object-Oriented Software Design) term project at Marmara University. It brings Customers, Restaurant Owners and Couriers together on one platform and keeps every order traceable from placement to delivery.

## Prerequisites

| Tool | Version |
|---|---|
| Python | 3.12+ |
| Docker with Docker Compose | Optional |

## Setup, run and test

Run all commands from the repository root.

```bash
python -m venv venv && source venv/bin/activate && pip install -e .
export FOODFLOW_TIME=2026-11-20T21:30
python -m uvicorn foodflow_catalog.main:app --app-dir services/catalog --host 127.0.0.1 --port 8001
python -m uvicorn foodflow_ordering.main:app --app-dir services/ordering --host 127.0.0.1 --port 8002
python -m uvicorn foodflow_delivery.main:app --app-dir services/delivery --host 127.0.0.1 --port 8003
python -m foodflow_client.main
pytest -q

```

With Docker Compose:

```bash
export FOODFLOW_TIME=2026-11-20T21:30
docker compose up --build

```

`FOODFLOW_TIME=YYYY-MM-DDTHH:MM` fixes the clock for demos. Without it the system clock is used.

## Current console flow

* **Customer:** register or continue by e-mail, browse restaurants, manage the cart, place orders and view order history.
* **Restaurant owner:** log in with the restaurant ID and PIN, change prices and availability, accept or reject orders and mark orders ready.
* **Courier:** log in with the courier ID and PIN, go online or offline, pick up and deliver assigned orders.

See [docs/sample-run.txt](https://www.google.com/search?q=docs/sample-run.txt) for a demo session.

## Data and saved state

Databases live under `data/state/` (`catalog.db`, `ordering.db`, `delivery.db`) and logs under `logs/`. Reset local state with `rm -rf data/state logs`.

## Project structure

```text
.
├── client/
├── services/
│   ├── catalog/
│   ├── ordering/
│   └── delivery/
├── data/
├── docs/
├── tests/
└── docker-compose.yml

```

## Documentation

* [Vision and scope](https://www.google.com/search?q=docs/vision.md)
* [Use cases](https://www.google.com/search?q=docs/use-cases.md)
* [Supplementary specification](https://www.google.com/search?q=docs/supplementary-spec.md)
* [Glossary](https://www.google.com/search?q=docs/glossary.md)
* [Iteration plan](https://www.google.com/search?q=docs/iteration-plan.md)
* [Service decomposition](https://www.google.com/search?q=docs/service-decomposition.md)
* [Sample console session](https://www.google.com/search?q=docs/sample-run.txt)
* [AI usage log](https://www.google.com/search?q=docs/ai-usage-log.md)
* [UML diagrams](https://www.google.com/search?q=docs/diagrams/)