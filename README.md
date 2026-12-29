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
python3 -m venv .venv
source .venv/bin/activate
pip install -e .
pytest -q
```

Start each service in its own terminal, with the virtual environment active:

```bash
export FOODFLOW_TIME=2026-11-20T21:30
python -m uvicorn foodflow_catalog.main:app --port 8001
```

```bash
export FOODFLOW_TIME=2026-11-20T21:30
python -m uvicorn foodflow_ordering.main:app --port 8002
```

```bash
export FOODFLOW_TIME=2026-11-20T21:30
python -m uvicorn foodflow_delivery.main:app --port 8003
```

Then start the console in a fourth terminal:

```bash
python -m foodflow_client.main
```

`FOODFLOW_TIME=YYYY-MM-DDTHH:MM` starts the clock of a service at that moment, after which it runs normally. Without it the system clock is used.

### With Docker Compose

```bash
docker compose up --build -d --wait
docker compose run --rm --build client
```

The first command starts the three services and the second one opens the console. The services start at `2026-11-20T21:30` unless `FOODFLOW_TIME` is set. Each service keeps its database and its log in its own volumes. `docker compose down` stops the services and keeps the data, `docker compose down -v` also deletes it.

## Current console flow

- **Customer:** register or continue by e-mail, browse restaurants, manage the cart, place orders and view order history.
- **Restaurant owner:** log in with the restaurant ID and PIN, change prices and availability, add menu items, accept or reject orders and mark orders ready.
- **Courier:** log in with the courier ID and PIN, go online or offline, pick up and deliver assigned orders.

See [docs/sample-run.txt](docs/sample-run.txt) for a demo session.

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

- [Vision and scope](docs/vision.md)
- [Use cases](docs/use-cases.md)
- [Supplementary specification](docs/supplementary-spec.md)
- [Glossary](docs/glossary.md)
- [Iteration plan](docs/iteration-plan.md)
- [Service decomposition](docs/service-decomposition.md)
- [Sample console session](docs/sample-run.txt)
- [AI usage log](docs/ai-usage-log.md)
- [UML diagrams](docs/diagrams/)
