# Supplementary Specification (FURPS+), Iteration 3

**Change log (I2 → I3).**
- The features F-1 to F-31 are unchanged. F-32 now has one log file per service.
- New requirements for the service architecture: R-9 to R-11 (another service is down), P-4 (timeout), S-12 (start with one command), S-13 (each service runs and stores its data alone) and IF-3 (HTTP and JSON).
- R-6, R-7, R-8, IC-1 and IC-2 now apply to each service, because each one has its own database.
- Java, Maven, Gson, JDBC and JUnit are replaced by Python, FastAPI, `sqlite3` and pytest in the P, S and + sections.
- P-1 is now 5 seconds per service instead of 2, because loading FastAPI takes longer.

Each requirement is checkable: it can be verified by a yes/no inspection, a unit test, or a measurement.
Terms follow `glossary.md`. BR-x refers to the business rules BR-1 to BR-18 of the Iteration 1 and Iteration 2 briefs. F-1 to F-15 come from Iteration 1, F-16 to F-32 from Iteration 2.

**Verification methods:** T = automated pytest test, D = demo / manual console run, I = inspection (code or document review), M = measurement.

## F: Functionality

| ID   | Requirement                                                                                                                                                                                       | BR           | Check |
|------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------|-------|
| F-1  | A Customer can register with name, e-mail address and Address (district + street), or continue as an existing Customer by e-mail address.                                                         | BR-8         | D     |
| F-2  | Registration is refused when the e-mail address does not contain `@` or is already used by another Customer.                                                                                      | BR-8         | T     |
| F-3  | The restaurant list shows all 6 restaurants from `restaurants.json`, each with cuisine, district, open/closed at the current time and the delivery fee for the Customer's Address.                | BR-10, BR-12 | T, D  |
| F-4  | Filtering by cuisine and/or district returns only matching restaurants; an empty result prints a polite "no restaurants found" message, not an error.                                             |              | T, D  |
| F-5  | A menu is shown grouped by Category, with a price for each menu item; unavailable items are marked as such.                                                                                       | BR-17        | D     |
| F-6  | Adding a menu item with a quantity from 1 to 20 succeeds; quantities 0 and 21 are rejected.                                                                                                       | BR-1         | T     |
| F-7  | Adding an item already in the cart increases the quantity of the existing Cart line; the cart never has two lines for the same menu item.                                                         | BR-3         | T     |
| F-8  | Adding an item from a second restaurant is refused and the cart stays unchanged.                                                                                                                  | BR-2         | T     |
| F-9  | The cart view shows every line total, the subtotal, the delivery fee and the total; Total = Subtotal + Delivery fee.                                                                              | BR-5, BR-12  | T, D  |
| F-10 | A Customer can change a quantity and remove an item; changed quantities obey the 1 to 20 range.                                                                                                   | BR-1         | T     |
| F-11 | Placing an order fails when the cart is empty or the Customer has no Address.                                                                                                                     | BR-4         | T     |
| F-12 | A successful order gets a unique order number, larger than the previous one (also after a restart), and the status PLACED.                                                                        | BR-6, BR-18  | T     |
| F-13 | After placing an order the cart is empty, and a receipt shows order number, order lines, subtotal, delivery fee, total and "cash on delivery".                                                    | BR-7         | T, D  |
| F-14 | An Order Line stores the item name and unit price at placement time; a later price change does not change an existing order's total.                                                              | BR-7, BR-17  | T     |
| F-15 | "My orders" lists the orders of the current Customer, including those from earlier runs, with status and courier.                                                                                 | BR-18        | D     |
| F-16 | An Owner logs in with the restaurant id and PIN; a wrong id or PIN is refused.                                                                                                                    |              | T, D  |
| F-17 | An Owner can add a menu item (name, category, price > 0), change a price and mark an item available or unavailable; only the Owner's own restaurant is affected.                                  | BR-17        | T, D  |
| F-18 | An unavailable item cannot be added to a cart; placing an order is refused while the cart holds an unavailable item; placed orders keep their prices.                                             | BR-7, BR-17  | T     |
| F-19 | A restaurant is open only within the opening hours of the current day; a missing day means closed; an interval such as 11:00-02:00 runs past midnight (open Saturday 01:30, closed Monday 01:30). | BR-10        | T     |
| F-20 | A closed restaurant cannot be ordered from: adding to the cart and placing an order are refused with a clear message.                                                                             | BR-10        | T     |
| F-21 | An order below the minimum basket is refused; an order exactly at the minimum basket is placed.                                                                                                   | BR-11        | T     |
| F-22 | Delivery fee = 15.00 TL + 7.00 TL per started kilometre between restaurant and delivery district (R01 to Kadıköy 29.00 TL, R05 57.00 TL, R02 85.00 TL); it is fixed at placement.                 | BR-12        | T     |
| F-23 | An Owner lists the restaurant's PLACED orders, accepts one with a preparation time of 5 to 90 minutes (4 and 91 are refused) or rejects it with a reason, and marks an ACCEPTED order READY.      | BR-13, BR-14 | T     |
| F-24 | A Customer can cancel an order only while it is PLACED; cancelling an ACCEPTED order is refused.                                                                                                  | BR-13        | T     |
| F-25 | Order status changes only along PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED, PLACED → REJECTED and PLACED → CANCELLED; every other change is refused; the final states cannot change.       | BR-14        | T     |
| F-26 | A Courier logs in with id and PIN and goes online or offline; a Courier with a job cannot go offline.                                                                                             | BR-16        | T, D  |
| F-27 | An accepted order is assigned to the nearest online Courier without a job, measured from the Courier's district to the restaurant's district; ties go to the lowest courier id.                   | BR-15        | T     |
| F-28 | If no Courier is free, the accepted order waits; waiting orders are assigned oldest first when a Courier goes online or delivers.                                                                 | BR-15        | T     |
| F-29 | After a delivery the Courier's current district is the delivery district.                                                                                                                         | BR-15        | T     |
| F-30 | A Courier has at most one active job; only the assigned Courier can pick up and deliver an order; pick-up requires READY.                                                                         | BR-16        | T     |
| F-31 | (Should) Customers see status and courier of their orders, Owners see their open orders, Couriers see their current job.                                                                          |              | D     |
| F-32 | (Should) Each service writes every request and every refusal to its own file: `logs/catalog.log`, `logs/ordering.log` or `logs/delivery.log`.                                                     |              | D, I  |

## U: Usability

| ID  | Requirement                                                                                                                                                                                   | BR   | Check |
|-----|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------|-------|
| U-1 | Every monetary amount shown to the user has exactly two decimals followed by " TL" (e.g. `305.00 TL`). Checked on restaurant list, menu, cart and receipt.                                    | BR-5 | T, D  |
| U-2 | Every Invalid input and every refusal (closed restaurant, minimum basket, wrong courier, service not available) produces one clear message that says what was wrong and what the user can do. | BR-9 | D     |
| U-3 | A `help` command lists all commands with their syntax for the current user role (customer, owner, courier).                                                                                   | BR-9 | D     |
| U-4 | Turkish characters (ç, ğ, ı, ö, ş, ü, İ) in restaurant, item and district names are displayed correctly on the console (UTF-8).                                                               |      | D     |
| U-5 | The prompt shows the current user (e.g. `owner R01 >`), and one command switches the current user.                                                                                            |      | D     |
| U-6 | The console client uses the glossary terms (Cart, Order, Menu item, Delivery fee, Subtotal, Total, Job) in all output.                                                                        |      | I     |

## R: Reliability

| ID   | Requirement                                                                                                                                                                                                                                    | BR           | Check |
|------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------|-------|
| R-1  | Invalid input (unknown command, missing argument, non-numeric value, unknown id, wrong PIN, malformed e-mail) never terminates the program; the prompt returns.                                                                                | BR-9         | D     |
| R-2  | No uncaught exception or stack trace is shown to the user during the demo script or when entering invalid values.                                                                                                                              | BR-9         | D     |
| R-3  | A refused operation leaves the cart, the orders and the stored state unchanged.                                                                                                                                                                | BR-2, BR-14  | T     |
| R-4  | Domain objects are validated in their constructors: a MenuItem with price ≤ 0, a Cart line with quantity outside 1 to 20 or a Customer with an invalid e-mail cannot be created.                                                               | BR-1, BR-8   | T     |
| R-5  | Order numbers are unique and strictly increasing across all orders, also across restarts.                                                                                                                                                      | BR-6, BR-18  | T     |
| R-6  | If the seed file of a service (`restaurants.json`, `districts.json`, `couriers.json`) is missing or malformed at the first start, the service prints a clear error and does not start with partial data.                                       | BR-9         | D     |
| R-7  | Each service restores its own data after a restart: Catalog the menus, Ordering the customers, carts and orders, Delivery the couriers, jobs and waiting entries. Damaged data is reported and that service does not start.                    | BR-18        | T, D  |
| R-8  | A DAL round trip in each service (save, then load with a new repository) returns the same objects; an operation that changes several tables runs in one transaction.                                                                           | BR-18        | T     |
| R-9  | If another service does not answer, the caller refuses the operation with 503 and a clear message and leaves its own data unchanged. Example: Delivery is stopped while an owner accepts, so the order stays PLACED.                           | BR-9, BR-15  | T, D  |
| R-10 | When one service is stopped, the others keep running and operations that do not need it still work. Example: an owner can list PLACED orders while Delivery is stopped.                                                                        |              | D     |
| R-11 | When the stopped service runs again, the refused operation can be repeated; a repeated accept never creates a second job for the same order.                                                                                                   | BR-15, BR-16 | T, D  |

## P: Performance

| ID  | Requirement                                                                                                                                                         | Check |
|-----|---------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------|
| P-1 | Each service starts (seed or saved data loaded) in at most 5 seconds.                                                                                               | M     |
| P-2 | With all services running, every read command (list, filter, view cart, list orders) responds within 200 ms; every command that writes to a database within 500 ms. | M     |
| P-3 | `python -m pytest` finishes in under 60 seconds on a normal student laptop.                                                                                         | M     |
| P-4 | Every call from one service to another has a timeout of 2 seconds.                                                                                                  | T, I  |

## S: Supportability

| ID   | Requirement                                                                                                                                                                                             | Check |
|------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------|
| S-1  | Each service has the packages `api`, `domain` and `dal`; dependencies point `api → domain ← dal`.                                                                                                       | I     |
| S-2  | No module in `domain` imports FastAPI, Pydantic, `sqlite3`, `httpx` or `json`, or reads the real clock; the routers and the console client contain no business rules (BR-1 to BR-18) and no SQL.        | I     |
| S-3  | Only `dal` contains SQL, HTTP calls to other services and the reading of seed files; the repository and gateway Protocols live in `domain` and are implemented in `dal`.                                | I     |
| S-4  | Each rule BR-1 to BR-18 belongs to one service (see `service-decomposition.md`) and is implemented there in one class.                                                                                  | I     |
| S-5  | The order status changes only through the methods of `Order`, order lines are an immutable tuple, and there is no mutable global list of domain objects.                                                | I     |
| S-6  | Class, method and attribute names follow the glossary and the Python naming conventions (PascalCase classes, snake_case methods and attributes, UPPER_SNAKE_CASE constants).                            | I     |
| S-7  | The README lets a new person install, test and run the system with `pip install -r requirements.txt`, `python -m pytest` and the run script only.                                                       | D     |
| S-8  | The clock, the repositories and the gateways are passed in through constructors; the objects of a service are created and connected in its `main.py`.                                                   | I     |
| S-9  | The service design (D2 to D5) is committed before the service code, and all design diagrams match the code at tag `iteration-3`.                                                                        | I     |
| S-10 | At least 10 pytest tests: domain rules, two API tests with `TestClient`, one DAL round trip and one domain test with a fake of another service; they use neither the real clock nor the real databases. | T, I  |
| S-11 | Functions and methods have type hints; GRASP/SOLID decisions are marked in code comments or diagram notes.                                                                                              | I     |
| S-12 | One command (`run.sh` or `run.ps1`) starts the three services and the console client, all with the same `FOODFLOW_TIME`.                                                                                | D     |
| S-13 | Each service starts and is tested alone, on its own port and with its own database; no service imports the code or reads the data of another one.                                                       | T, I  |

## +: Additional categories

| Category                   | Relevant?       | ID    | Requirement or reason                                                                                                                                                                                                                                                | Check |
|----------------------------|-----------------|-------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------|
| Design constraints         | Yes             | DC-1  | The system uses Python 3.12+, FastAPI, `httpx`, `uvicorn` and pytest, with a console client only.                                                                                                                                                                    | I     |
| Design constraints         | Yes             | DC-2  | The architecture is three services (Catalog 8001, Ordering 8002, Delivery 8003) with synchronous HTTP calls; each service has the tiers `api`, `domain`, `dal` (see S-1).                                                                                            | I     |
| Design constraints         | Yes             | DC-3  | Persistence uses the standard `sqlite3` module with parameterised SQL; no ORM, no pickle, no dumping of objects with `__dict__`. Pydantic models are only for requests and responses.                                                                                | I     |
| Implementation constraints | Yes             | IC-1  | Seed data is read from JSON files at the first start only: Catalog reads `restaurants.json`, Ordering `districts.json`, Delivery `couriers.json` and its own copy of `districts.json`. No such data is hard-coded in Python.                                         | I     |
| Implementation constraints | Yes             | IC-2  | Each service stores its data in its own SQLite database through our own DAL; the schema is in `dal/schema.sql` of the service.                                                                                                                                       | I     |
| Implementation constraints | Yes             | IC-3  | No mutable static lists of restaurants, orders or couriers exist.                                                                                                                                                                                                    | I     |
| Implementation constraints | Yes             | IC-4  | Every service uses the system clock by default; `FOODFLOW_TIME=2026-11-20T21:30` starts the clock at the given moment, after which it runs normally.                                                                                                                 | D     |
| Interface constraints      | Yes             | IF-1  | `restaurants.json` is UTF-8 with `restaurants[]` → `id`, `name`, `cuisine`, `district`, `minimumBasket`, `ownerPin`, `openingHours` (MONDAY to SUNDAY, `"HH:MM-HH:MM"`), `menu[]` (`id`, `name`, `category`, `price`, `available`). `deliveryFee` is no longer used. | T     |
| Interface constraints      | Yes             | IF-2  | `districts.json` holds `districts[]`, `sameDistrictKm` and symmetric `distances[]` (`a`, `b`, `km`); `couriers.json` holds `couriers[]` (`id`, `name`, `district`, `pin`).                                                                                           | T     |
| Interface constraints      | Yes             | IF-3  | The services and the client exchange UTF-8 JSON over HTTP. A refusal is `{"detail": "..."}` with 400, 404, 409 or 503. The endpoints are in `docs/api/`.                                                                                                             | T, I  |
| Business rules / currency  | Yes             | BRU-1 | All amounts are in Turkish Lira (TL); the only payment method is cash on delivery.                                                                                                                                                                                   | D     |
| Packaging / delivery       | Yes             | PK-1  | The submission is the tag `iteration-3` on `main`, plus `Analysis-Design.pdf`, `I3-report.pdf` and the zip, uploaded by one team member only.                                                                                                                        | I     |
| Localisation / i18n        | Partly relevant | ,     | Only the Turkish characters in data need correct display (U-4). Multiple UI languages are not required.                                                                                                                                                              | ,     |
| Concurrency / scalability  | Partly relevant | ,     | Few users and little data. Two changes of one order at the same time cannot overwrite each other, because Ordering checks the old status when it saves (BR-14).                                                                                                      | ,     |

## Consistency with BR-5, BR-9, BR-12 and BR-18

- **BR-5 / BR-12:** F-9, F-13, F-22 and U-1 fix the formula (Total = Subtotal + Delivery fee, fee from distance) and the display format (two decimals + " TL").
- **BR-9:** U-2, U-3, R-1, R-2, R-6 and R-9 require clear messages, no termination and no stack traces for Invalid input or a stopped service.
- **BR-18:** R-5, R-7, R-8 and IC-2 require that the data of each service survives a restart and that damaged data stops only that service.

## Traceability: business rules → requirements

| BR    | Requirements                 |
|-------|------------------------------|
| BR-1  | F-6, F-10, R-4               |
| BR-2  | F-8, R-3                     |
| BR-3  | F-7                          |
| BR-4  | F-11                         |
| BR-5  | F-9, U-1                     |
| BR-6  | F-12, R-5                    |
| BR-7  | F-13, F-14, F-18             |
| BR-8  | F-1, F-2, R-4                |
| BR-9  | U-2, U-3, R-1, R-2, R-6, R-9 |
| BR-10 | F-3, F-19, F-20              |
| BR-11 | F-21                         |
| BR-12 | F-3, F-9, F-22               |
| BR-13 | F-23, F-24                   |
| BR-14 | F-23, F-25, R-3              |
| BR-15 | F-27, F-28, F-29, R-9, R-11  |
| BR-16 | F-26, F-30, R-11             |
| BR-17 | F-5, F-17, F-18              |
| BR-18 | F-12, F-15, R-5, R-7, R-8    |
