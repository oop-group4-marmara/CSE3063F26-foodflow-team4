# FoodFlow - CSE3063F26 Team 4

FoodFlow is a console-based food ordering application built as the CSE3063 (Object-Oriented Software Design) term project at Marmara University. It brings Customers, Restaurants and Couriers together on one platform and keeps every order traceable from placement to delivery.

## Prerequisites

| Tool  | Version |
|-------|---------|
| Java  | JDK 21  |
| Maven | 3.9.x   |

## Build, run and test

Run all commands from the repository root.

| Task                                 | Command                                                       |
|--------------------------------------|---------------------------------------------------------------|
| Compile                              | `mvn compile`                                                 |
| Run the console application          | `mvn -q compile exec:java`                                    |
| Run with a start time                | `mvn -q compile exec:java -Dexec.args="--time=2026-11-20T21:30"` |
| Run the unit tests (JUnit)           | `mvn test`                                                    |
| Build the JAR (runs tests)           | `mvn package`                                                 |
| Clean build outputs                  | `mvn clean`                                                   |

`mvn package` writes `target/foodflow-1.0-SNAPSHOT.jar`. The same `mvn -B package` command runs on every push and pull request to `main` through GitHub Actions.

Maven downloads the SQLite JDBC driver (`org.xerial:sqlite-jdbc`) with the other dependencies, so SQLite does not need to be installed. `mvn test` creates its databases in temporary folders and does not touch `data/state/`.

`--time=YYYY-MM-DDTHH:MM` starts the application clock at that moment, after which it runs normally. Without it the system clock is used. Opening hours and order times follow this clock.

## Current console flow

The welcome menu chooses the role:

- **Customer:** register or continue by e-mail, browse and filter restaurants, add items to the cart, place the order (cash on delivery), and list or cancel orders under "My orders".
- **Restaurant owner:** log in with the restaurant ID and PIN, change prices and availability, add menu items, accept or reject orders and mark them ready.
- **Courier:** log in with the courier ID and PIN, go online or offline, pick up and deliver the assigned order.

See [docs/sample-run.txt](docs/sample-run.txt) for a full demo session, including a restart.

## Data and saved state

Reference data is read from `data/restaurants.json`, `data/districts.json` and `data/couriers.json`. Customers, orders, menu changes and courier states are saved to the SQLite database `data/state/foodflow.db`, created from `docs/schema.sql` on the first run. They are restored when the application starts again. If the database is damaged or a reference file is missing, FoodFlow prints an error and does not start.

To start again from the reference data, delete `data/state/`. Every operation and refusal is written to `logs/foodflow.log`. Both folders are ignored by git.

## Project structure

```
.
├── data/
│   ├── restaurants.json          # Restaurant, menu, opening hours and owner PIN data
│   ├── districts.json            # Districts and distances
│   ├── couriers.json             # Couriers and PINs
│   └── state/foodflow.db         # Saved state (created on the first run, not in git)
├── docs/                         # Vision, use cases, glossary, iteration plans, UML diagrams, schema.sql
├── logs/foodflow.log             # Operation and refusal log (not in git)
├── src/main/java/edu/marmara/cse3063/foodflow/
│   ├── App.java                  # Application entry point and object wiring
│   ├── domain/                   # Models, business rules and repository interfaces
│   ├── dal/                       # SQLite repositories, district lookup and JSON loading
│   └── ui/                       # Console UI
└── pom.xml
```

## Layers and packages

FoodFlow has three layers under `edu.marmara.cse3063.foodflow`. The root-package `App` wires the repositories at startup and starts the console.

| Layer | Responsibility |
| --- | --- |
| [UI](src/main/java/edu/marmara/cse3063/foodflow/ui/LAYER-DEFINITION.md) | Reads console input, keeps track of the active customer and renders domain models directly. |
| [Domain](src/main/java/edu/marmara/cse3063/foodflow/domain/LAYER-DEFINITION.md) | Owns registration, restaurant filtering, cart rules and order placement. Defines the repository interfaces in `domain.repositories`. |
| [Data access](src/main/java/edu/marmara/cse3063/foodflow/dal/LAYER-DEFINITION.md) | Implements domain repository interfaces and loads JSON reference data and SQLite state. |

## Documentation

- [Vision and scope](docs/vision.md)
- [Use cases](docs/use-cases.md)
- [Supplementary specification](docs/supplementary-spec.md)
- [Glossary](docs/glossary.md)
- [Iteration plan](docs/iteration-plan.md)
- [Sample console session](docs/sample-run.txt)
- [AI usage log](docs/ai-usage-log.md)
- [UML diagrams](docs/diagrams/)
