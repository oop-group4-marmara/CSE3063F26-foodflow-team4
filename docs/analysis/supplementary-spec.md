# Supplementary Specification (FURPS+), Iteration 2

Each requirement is checkable: it can be verified by a yes/no inspection, a unit test, or a measurement.
Terms follow `glossary.md`. BR-x refers to the business rules BR-1 to BR-18 of the Iteration 1 and Iteration 2 briefs. F-1 to F-15 come from Iteration 1 (revised where Iteration 2 changes them), F-16 and later are new.

**Verification methods:** T = automated JUnit test, D = demo / manual console run, I = inspection (code or document review), M = measurement.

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
| F-32 | (Should) Every system operation and every refusal is written to `logs/foodflow.log`.                                                                                                              |              | D, I  |

## U: Usability

| ID  | Requirement                                                                                                                                                            | BR   | Check |
|-----|------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------|-------|
| U-1 | Every monetary amount shown to the user has exactly two decimals followed by " TL" (e.g. `305.00 TL`). Checked on restaurant list, menu, cart and receipt.             | BR-5 | T, D  |
| U-2 | Every Invalid input and every refusal (closed restaurant, minimum basket, wrong courier) produces one clear message that says what was wrong and what the user can do. | BR-9 | D     |
| U-3 | A `help` command lists all commands with their syntax for the current user role (customer, owner, courier).                                                            | BR-9 | D     |
| U-4 | Turkish characters (ç, ğ, ı, ö, ş, ü, İ) in restaurant, item and district names are displayed correctly on the console (UTF-8).                                        |      | D     |
| U-5 | The prompt shows the current user (e.g. `owner R01 >`), and one command switches the current user.                                                                     |      | D     |
| U-6 | The console UI uses the glossary terms (Cart, Order, Menu item, Delivery fee, Subtotal, Total, Job) in all output.                                                     |      | I     |

## R: Reliability

| ID  | Requirement                                                                                                                                                                                                                                    | BR          | Check |
|-----|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------|-------|
| R-1 | Invalid input (unknown command, missing argument, non-numeric value, unknown id, wrong PIN, malformed e-mail) never terminates the program; the prompt returns.                                                                                | BR-9        | D     |
| R-2 | No uncaught exception or stack trace is shown to the user during the demo script or when entering invalid values.                                                                                                                              | BR-9        | D     |
| R-3 | A refused operation leaves the cart, the orders and the stored state unchanged.                                                                                                                                                                | BR-2, BR-14 | T     |
| R-4 | Domain objects are validated in their constructors: a MenuItem with price ≤ 0, a Cart line with quantity outside 1 to 20 or a Customer with an invalid e-mail cannot be created.                                                               | BR-1, BR-8  | T     |
| R-5 | Order numbers are unique and strictly increasing across all orders, also across restarts.                                                                                                                                                      | BR-6, BR-18 | T     |
| R-6 | If a reference data file (`restaurants.json`, `districts.json`, `couriers.json`) is missing or malformed, the program prints a clear error and exits cleanly instead of starting with partial data.                                            | BR-9        | D     |
| R-7 | Customers, orders (status, fee, courier), menu changes and couriers (online state, district, job) are restored after a restart; missing state means "nothing yet"; damaged state is reported and the program does not start with partial data. | BR-18       | T, D  |
| R-8 | A DAL round trip (save, load into fresh repositories) returns the same customers, orders, menus and couriers; an operation that changes several tables runs in one transaction.                                                                | BR-18       | T     |

## P: Performance

| ID  | Requirement                                                                                                                                | Check |
|-----|--------------------------------------------------------------------------------------------------------------------------------------------|-------|
| P-1 | Start-up (reference data and stored state loaded) takes at most 2 seconds.                                                                 | M     |
| P-2 | Every read command (list, filter, view cart, list orders) responds within 200 ms; every command that writes to the database within 500 ms. | M     |
| P-3 | `mvn -q test` finishes in under 60 seconds on a normal student laptop.                                                                     | M     |

## S: Supportability

| ID   | Requirement                                                                                                                                                                                  | Check |
|------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------|
| S-1  | The code is split into the packages `ui`, `domain` and `dal` under `edu.marmara.cse3063.foodflow`; dependencies point `ui → domain ← dal`.                                                   | I     |
| S-2  | No class in `domain` uses `System.out`, `System.in`, `java.io`, `java.sql`, Gson, file names, SQL or the real clock; the `ui` package contains no business rules (BR-1 to BR-18) and no SQL. | I     |
| S-3  | Only `dal` references JDBC, SQLite, Gson or the data files; the repository interfaces live in `domain` and are implemented in `dal`.                                                         | I     |
| S-4  | Each rule BR-1 to BR-18 is implemented in one class, named in the glossary or report.                                                                                                        | I     |
| S-5  | All fields are private, collections are returned as copies or unmodifiable views, and there is no mutable static state except deliberate counters.                                           | I     |
| S-6  | Class, method and field names follow the glossary and the naming conventions (PascalCase classes, camelCase methods, UPPER_SNAKE_CASE constants).                                            | I     |
| S-7  | The README lets a new person build, test and run the application, including the SQLite set-up, with `mvn -q test` and `mvn -q compile exec:java` only.                                       | D     |
| S-8  | A `java.time.Clock` and the repositories are passed in through constructors; objects are created and wired in one composition root in `main`.                                                | I     |
| S-9  | The design diagrams (SSDs, DCD, design sequence diagrams, package diagram) are committed before the code (tag `i2-design`) and match the code at tag `iteration-2`.                          | I     |
| S-10 | At least 10 JUnit tests check rules (at least one for each of BR-10 to BR-16) and one DAL round trip; they use neither the real clock nor the real state database.                           | T, I  |
| S-11 | Every public class and public method of `domain` and `dal` has Javadoc; GRASP/SOLID decisions are marked with a comment in the code.                                                         | I     |

## +: Additional categories

| Category                   | Relevant?       | ID    | Requirement or reason                                                                                                                                                                                                                                                | Check |
|----------------------------|-----------------|-------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------|
| Design constraints         | Yes             | DC-1  | The system uses Java 21, Maven 3.9+, Gson, JUnit and `sqlite-jdbc`, with a console UI only.                                                                                                                                                                          | I     |
| Design constraints         | Yes             | DC-2  | The architecture is three tiers: `ui`, `domain`, `dal` (see S-1).                                                                                                                                                                                                    | I     |
| Design constraints         | Yes             | DC-3  | Persistence uses plain JDBC with `PreparedStatement`; no ORM or persistence framework, no reflection-based dumping of domain objects, no Java serialization.                                                                                                         | I     |
| Implementation constraints | Yes             | IC-1  | Reference data is read from `data/restaurants.json`, `data/districts.json` and `data/couriers.json` and never changed at run time; no such data is hard-coded in Java.                                                                                               | I     |
| Implementation constraints | Yes             | IC-2  | The state of the running system is stored in an SQLite database through our own DAL; the schema is in `docs/schema.sql`.                                                                                                                                             | I     |
| Implementation constraints | Yes             | IC-3  | No mutable static lists of restaurants, orders or couriers exist.                                                                                                                                                                                                    | I     |
| Implementation constraints | Yes             | IC-4  | The program uses the system clock by default; the option `--time=2026-11-20T21:30` starts the clock at the given moment, after which it runs normally.                                                                                                               | D     |
| Interface constraints      | Yes             | IF-1  | `restaurants.json` is UTF-8 with `restaurants[]` → `id`, `name`, `cuisine`, `district`, `minimumBasket`, `ownerPin`, `openingHours` (MONDAY to SUNDAY, `"HH:MM-HH:MM"`), `menu[]` (`id`, `name`, `category`, `price`, `available`). `deliveryFee` is no longer used. | T     |
| Interface constraints      | Yes             | IF-2  | `districts.json` holds `districts[]`, `sameDistrictKm` and symmetric `distances[]` (`a`, `b`, `km`); `couriers.json` holds `couriers[]` (`id`, `name`, `district`, `pin`).                                                                                           | T     |
| Business rules / currency  | Yes             | BRU-1 | All amounts are in Turkish Lira (TL); the only payment method is cash on delivery.                                                                                                                                                                                   | D     |
| Packaging / delivery       | Yes             | PK-1  | The submission is the tag `iteration-2` on `main` (and `i2-design`), plus `RAD.pdf`, `Design.pdf`, `I2-report.pdf` and the zip, uploaded by one team member only.                                                                                                    | I     |
| Localisation / i18n        | Partly relevant | ,     | Only the Turkish characters in data need correct display (U-4). Multiple UI languages are not required.                                                                                                                                                              | ,     |
| Concurrency / scalability  | Not relevant    | ,     | One user at a time, 6 restaurants, 35 items and 6 couriers; no multi-user or large-data needs in I2.                                                                                                                                                                 | ,     |

## Consistency with BR-5, BR-9, BR-12 and BR-18

- **BR-5 / BR-12:** F-9, F-13, F-22 and U-1 fix the formula (Total = Subtotal + Delivery fee, fee from distance) and the display format (two decimals + " TL").
- **BR-9:** U-2, U-3, R-1, R-2 and R-6 require clear messages, no termination and no stack traces for Invalid input.
- **BR-18:** R-5, R-7, R-8 and IC-2 require that state survives a restart and that damaged state stops the program.

## Traceability: business rules → requirements

| BR    | Requirements                |
|-------|-----------------------------|
| BR-1  | F-6, F-10, R-4              |
| BR-2  | F-8, R-3                    |
| BR-3  | F-7                         |
| BR-4  | F-11                        |
| BR-5  | F-9, U-1                    |
| BR-6  | F-12, R-5                   |
| BR-7  | F-13, F-14, F-18            |
| BR-8  | F-1, F-2, R-4               |
| BR-9  | U-2, U-3, R-1, R-2, R-6     |
| BR-10 | F-3, F-19, F-20             |
| BR-11 | F-21                        |
| BR-12 | F-3, F-9, F-22              |
| BR-13 | F-23, F-24                  |
| BR-14 | F-23, F-25, R-3             |
| BR-15 | F-27, F-28, F-29            |
| BR-16 | F-26, F-30                  |
| BR-17 | F-5, F-17, F-18             |
| BR-18 | F-12, F-15, R-5, R-7, R-8   |
