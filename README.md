# FoodFlow - CSE3063F26 Team 4

FoodFlow is a console-based food ordering application built as the CSE3063 (Object-Oriented Software Design) term project at Marmara University. It brings Customers, Restaurants and Couriers together on one platform and keeps every order traceable from placement to delivery.

## Prerequisites

| Tool  | Version |
|-------|---------|
| Java  | JDK 21  |
| Maven | 3.9.x   |

## Build, run and test

Run all commands from the repository root.

| Task                        | Command                       |
|-----------------------------|-------------------------------|
| Compile                     | `mvn compile`                 |
| Run the console application | `mvn -q compile exec:java`    |
| Run the unit tests (JUnit)  | `mvn test`                    |
| Build the JAR (runs tests)  | `mvn package`                 |
| Clean build outputs         | `mvn clean`                   |

`mvn package` writes `target/foodflow-1.0-SNAPSHOT.jar`. The same `mvn -B package` command runs on every push and pull request to `main` through GitHub Actions.

## Iteration 2 demo

Run `mvn -q compile exec:java "-Dexec.args=--time=2026-11-20T21:30"` from the repository root. The clock starts at the supplied local time and advances during the session. Omit the argument to use the system clock.

On first launch, FoodFlow reads the three JSON files under `data/`, applies `docs/schema.sql` and seeds menus and couriers in `data/state/foodflow.db`. SQLite runs inside the application. Keep the JSON files in place on later launches. FoodFlow checks the database and restores saved changes. Back up the state file before attempting recovery if startup reports damage.

Register a customer or continue by e-mail. Browse and filter restaurants, add available items and check the minimum before confirming a cash order. A customer can cancel a PLACED order with option 6. Switch users to log in as an owner or courier with the corresponding ID and PIN. Owners manage menus and process orders. Online couriers pick up READY orders assigned to them.

See [the demo transcript](docs/sample-run.txt) for the three-role flow and restart. Use a fresh checkout for the original starting data. Operations and refusals appear in `logs/foodflow.log`.

## Project structure

```
.
├── data/
│   ├── restaurants.json          # Restaurants and initial menus
│   ├── districts.json            # Road distances
│   └── couriers.json             # Initial couriers
├── docs/                         # Vision, use cases, glossary, iteration plans, UML diagrams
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

- [Requirements and use cases](docs/analysis/traceability.md)
- [Vision and scope](docs/analysis/vision.md)
- [Use cases](docs/analysis/use-cases.md)
- [Supplementary specification](docs/analysis/supplementary-spec.md)
- [Glossary](docs/analysis/glossary.md)
- [Iteration plan](docs/iteration-plan.md)
- [Sample console session](docs/sample-run.txt)
- [AI usage log](docs/ai-usage-log.md)
- [UML diagrams](docs/diagrams/)
