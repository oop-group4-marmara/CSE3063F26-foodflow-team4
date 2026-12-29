# FoodFlow - CSE3063F26 Team 4

FoodFlow is a microservice-based food ordering system built as the CSE3063 (Object-Oriented Software Design) term project at Marmara University. It brings Customers, Restaurant Owners and Couriers together on one platform and keeps every order traceable from placement to delivery.

## Prerequisites

| Tool | Version |
|---|---|
| Python | 3.12+ |
| Docker with Docker Compose | Optional |

On Ubuntu also install `python3-venv`.

## Run

Run one command from the repository root. The first run creates `.venv` and installs the packages with pip, so it needs internet and takes about a minute.

Windows (PowerShell):

```powershell
$env:FOODFLOW_TIME = "2026-11-20T21:30"
powershell -ExecutionPolicy Bypass -File run.ps1
```

Linux / macOS:

```bash
FOODFLOW_TIME=2026-11-20T21:30 ./run.sh
```

The script starts the three services and then opens the console. Choose `0. Exit` in the console to stop everything. On Windows each service opens in its own window. If the first run is interrupted, delete `.venv` and run the script again.

`FOODFLOW_TIME=YYYY-MM-DDTHH:MM` starts the clock of all three services at that moment, after which it runs normally. Without it the system clock is used.

| Service  | Port | Database                 | Log file            |
|----------|------|--------------------------|---------------------|
| Catalog  | 8001 | `data/state/catalog.db`  | `logs/catalog.log`  |
| Ordering | 8002 | `data/state/ordering.db` | `logs/ordering.log` |
| Delivery | 8003 | `data/state/delivery.db` | `logs/delivery.log` |

### Test

After the first run, use `.venv\Scripts\python -m pytest` on Windows or `.venv/bin/python -m pytest` on Linux / macOS. To test one service, add its folder, for example `services/catalog`.

### With Docker Compose

```bash
docker compose up --build -d --wait
docker compose run --rm --build client
```

The first command starts the three services and the second one opens the console. The services start at `2026-11-20T21:30` unless `FOODFLOW_TIME` is set. Each service keeps its database and its log in its own volumes. `docker compose down` stops the services and keeps the data, `docker compose down -v` also deletes it.

## Demo script

Delete `data/state/` first to start from the seed data, then start with `FOODFLOW_TIME=2026-11-20T21:30`.

1. Owner `R01` (PIN `1971`) logs in, changes the price of `R01-02` and marks `R01-04` unavailable.
2. Couriers `C01` (PIN `3217`) and `C06` (PIN `6655`) go online.
3. A customer from Kadıköy registers and opens the menu of R01. Adding `R01-04` is refused.
4. The customer adds one `R01-05` and places the order. It is refused because it is below the minimum basket.
5. The customer adds `R01-02` and places the order. The delivery fee is 29.00 TL.
6. Owner R01 accepts the order with 20 minutes and C01 is assigned. The owner marks it ready.
7. C06 tries to pick it up and is refused. C01 picks it up and delivers it.
8. The customer places another order. Stop Delivery and accept the order as the owner. It is refused and the order stays `PLACED`.
9. Start Delivery again and accept the order.
10. Exit, run the script again and check "My orders". The data is still there.

To stop only Delivery, close its window on Windows or run `pkill -f foodflow_delivery` on Linux / macOS. To start it again, open a new terminal in the repository root:

```powershell
$env:FOODFLOW_TIME = "2026-11-20T21:30"
.venv\Scripts\python -m uvicorn foodflow_delivery.main:app --port 8003
```

```bash
FOODFLOW_TIME=2026-11-20T21:30 .venv/bin/python -m uvicorn foodflow_delivery.main:app --port 8003
```

Stop this one with Ctrl+C when you finish.

## Current console flow

- **Customer:** register or continue by e-mail, browse restaurants, manage the cart, place orders and view order history.
- **Restaurant owner:** log in with the restaurant ID and PIN, change prices and availability, add menu items, accept or reject orders and mark orders ready.
- **Courier:** log in with the courier ID and PIN, go online or offline, pick up and deliver assigned orders.

See [docs/sample-run.txt](docs/sample-run.txt) for a demo session.

## Data and saved state

Each service creates its own database on the first run and writes every request and refusal to its own log file. To start again from the seed data, delete `data/state/` and `logs/`.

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
├── run.ps1
├── run.sh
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
