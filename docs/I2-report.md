## 1. Design-to-Code Traceability

| Diagram Element | Code Class & Method / Field | GRASP / SOLID Principle |
| :--- | :--- | :--- |
| `CustomerMenu`, `OwnerMenu`, `CourierMenu` (`dcd-ui.puml`) | `edu.marmara.cse3063.foodflow.ui.*Menu` | **GRASP Controller & Low Coupling**: Parses CLI commands, delegates domain operations to rich domain models, and handles rule violations (`BR-9`). |
| `Customer.addItemToCart(...)` (`dsd-place-order.puml`) | `domain.models.Customer#addItemToCart` | **GRASP Information Expert & Creator**: `Customer` owns `Cart` and creates or updates `CartLine` instances (`BR-1`–`BR-3`, `BR-10`, `BR-17`). |
| `Customer.placeOrder(...)` (`dsd-place-order.puml`) | `domain.models.Customer#placeOrder` | **GRASP Creator & High Cohesion**: Validates minimum basket and availability, creates `Order` with snapshot `OrderLine`s (`BR-7`), and clears `Cart`. |
| `Order` state transitions (`dcd-domain.puml`) | `domain.models.Order#accept`, `reject`, `markReady`, `markPickedUp`, `markDelivered`, `cancel` | **GRASP Information Expert & SRP**: `Order` exclusively owns its `OrderStatus` lifecycle (`BR-13`, `BR-14`). |
| `Restaurant` menu and order handling (`dcd-domain.puml`) | `domain.models.Restaurant#addMenuItem`, `updateItemPrice`, `setItemAvailability`, `acceptOrder`, `rejectOrder`, `markOrderAsReady` | **GRASP Information Expert**: `Restaurant` owns its menu and opening hours (`BR-8`, `BR-10`, `BR-13`, `BR-17`). |
| `Courier.assignBestCourier(...)` (`dsd-process-order.puml`) | `domain.models.Courier#assignBestCourier`, `setOnlineStatus`, `pickUpOrder`, `deliverOrder` | **GRASP Information Expert & Low Coupling**: Encapsulates nearest-courier selection, lowest-ID tie-breaking, and FIFO queue assignment (`BR-15`, `BR-16`). |
| `District.calculateDeliveryFeeTo(...)` (`dcd-domain.puml`) | `domain.models.District#calculateDeliveryFeeTo` | **GRASP Information Expert**: Computes `15.00 + 7.00 * ceil(km)` from route distances (`BR-12`). |
| `OpeningHours.isOpen(...)` (`dcd-domain.puml`) | `domain.models.OpeningHours#isOpen` | **SOLID SRP & Information Expert**: Encapsulates weekday schedules and past-midnight wrap-around (`BR-10`). |
| `I*Repository` interfaces (`package-arch.puml`) | `domain.repositories.IOrderRepository`, `IRestaurantRepository`, `ICourierRepository`, `ICustomerRepository`, `IDistrictRepository` | **SOLID Dependency Inversion (DIP) & ISP**: Domain contracts are implemented by the DAL (`ui -> domain <- dal`). |
| `Sqlite*Repository`, `DatabaseManager` (`dcd-dal.puml`) | `dal.Sqlite*Repository`, `dal.DatabaseManager` | **GRASP Pure Fabrication & Protected Variations**: Isolates JDBC, prepared statements, transactions, and schema corruption checks (`BR-18`). |

---

## 2. Key Design Decisions & Alternatives

### Decision 1: Three-Tier Rich Domain Architecture (`ui -> domain <- dal`) vs. 4-Tier Service/DTO Architecture
* **Chosen:** Removed the Iteration 1 `application` service and DTO layers. Business logic is owned directly by rich domain entities (`Customer`, `Restaurant`, `Order`, `Courier`, `District`, `OpeningHours`). Repository interfaces belong to `domain.repositories`.
* **Alternatives Considered:** Keeping `IOrderService`, `IRestaurantService`, `ICourierService`, and DTO mappers between the UI and domain.
* **Trade-off:** The three-tier design eliminates redundant service and mapping boilerplate in a single-process CLI application while satisfying GRASP Information Expert and SOLID Dependency Inversion.

### Decision 2: `OrderLine` Price and Name Snapshot (`BR-7`)
* **Chosen:** `OrderLine` copies `itemName`, `unitPrice`, and `quantity` from `MenuItem` when the order is placed. These values are persisted in `order_lines`.
* **Alternatives Considered:** Referencing live `MenuItem` rows or versioning every menu-item row.
* **Trade-off:** A live reference would allow later menu changes to alter historical orders. Snapshotting provides historical immutability with a small schema.

### Decision 3: Courier Auto-Dispatch (`BR-15`)
* **Chosen:** `Courier.assignBestCourier(...)` performs nearest-courier selection, while `setOnlineStatus(true)` and `deliverOrder(...)` assign the oldest waiting order FIFO.
* **Alternatives Considered:** Embedding dispatch in `Order.accept(...)` or introducing a separate `CourierAssignmentService`.
* **Trade-off:** Dispatch in `Courier` keeps `Order` focused on its state machine and keeps courier availability, job limits, and district updates together.

### Decision 4: Hand-Written JDBC SQLite DAL (`BR-18`)
* **Chosen:** Plain JDBC with `sqlite-jdbc`, `PreparedStatement`, `docs/schema.sql`, startup integrity validation, and explicit transactions.
* **Alternatives Considered:** JSON state files or an ORM.
* **Trade-off:** Explicit transactions keep order placement, courier assignment, and delivery changes atomic across `orders`, `order_lines`, and `couriers`.

### Decision 5: Deterministic `java.time.Clock` Injection
* **Chosen:** `App.main` provides either a system clock or a clock initialized with `--time=YYYY-MM-DDTHH:MM`. Domain methods receive that clock.
* **Alternatives Considered:** Calling `LocalDateTime.now()` directly inside domain models.
* **Trade-off:** Clock injection makes opening-hours, order placement, and FIFO behaviour deterministic in tests and demonstrations.

---

## 3. Design Changes Made During Coding (`i2-design` → `iteration-2`)
1. **Three-Layer Architecture ([PR #143](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/pull/143)):** Transitioned the implementation to `ui -> domain <- dal`, removed the old application/service/DTO structure, and migrated logic to rich domain models.
2. **Repository Wiring Boundary (`App` Composition Root):** Wired `I*Repository` implementations into domain classes in `App.main`, preventing UI classes from depending directly on DAL implementations.
3. **Moved `getDistanceKm` from `IDistrictRepository` to `District`:** `IDistrictRepository` loads `District` objects; distance and fee calculations are implemented in `District`.
4. **Owner Authentication Signature:** `Restaurant.authenticateOwner(restaurantId, pin)` loads the restaurant through `IRestaurantRepository` rather than requiring the UI to fetch it first.
5. **Iteration 2 Design Document ([PR #93](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/pull/93)):** Updated `docs/ITERATION2_DESIGN.md` to document the three-layer architecture. PR #93 was a design-document change, not the implementation PR that removed the application layer.

---

## 4. Unit Test Summary (`D8`)

Automated tests use `mvn test`, `Clock.fixed(...)`, temporary databases, and isolated test repositories. PR #144 reported 159 passing tests before integration. The latest push to `main` also passed the Maven CI workflow.

| Test Case / Suite | Target Class | Rules Verified | Result |
| :--- | :--- | :--- | :--- |
| Opening hours and midnight wrap: Friday 11:00–02:00, open Saturday 01:30, closed Monday 01:30 | `OpeningHours`, `Restaurant` | `BR-10` | Pass |
| Minimum basket below threshold and exact threshold | `Customer`, `Restaurant` | `BR-11` | Pass |
| Distance-based delivery fees: `29.00 TL`, `57.00 TL`, `85.00 TL` | `District`, `Order` | `BR-12` | Pass |
| Preparation bounds, rejection reasons, and placement-only cancellation | `Order`, `Restaurant`, `Customer` | `BR-13` | Pass |
| Legal and illegal state transitions and final-state immutability | `Order` | `BR-14` | Pass |
| Nearest courier, lowest-ID tie-break, FIFO queue, and district update | `Courier`, `Restaurant` | `BR-15` | Pass |
| Single active job, wrong-courier operations, READY requirement, and offline restriction | `Courier`, `Order` | `BR-16` | Pass |
| Menu edits and availability; preservation of historical order prices | `Restaurant`, `Customer`, `Order` | `BR-7`, `BR-17` | Pass |
| SQLite round-trip persistence and damaged-database startup failure | `Sqlite*Repository`, `DatabaseManager` | `BR-18` | Pass |

---

## 5. GitHub and Submission Status

### Verified on 13 December 2026
* The repository is public and has `i2-design` and `iteration-1` tags.
* The `iteration-2` tag is **not yet present** and must be created on `main` before final submission.
* [PR #143](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/pull/143) correctly implements the three-layer transition and was merged.
* [PR #93](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/pull/93) was merged and modified only `docs/ITERATION2_DESIGN.md`.
* [PR #159](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/pull/159), “Update contracts.md,” is open and should be merged or closed before tagging the final submission.
* The latest pushes to `main` passed both the Maven build workflow and the Checkstyle validation workflow.
* The report should be regenerated or reviewed after the open PR is resolved and immediately before creating `iteration-2`.

### Technical Risks
1. **Diagram-to-Code Drift:** Keep PlantUML sources synchronized with Java signatures and verify before tagging.
2. **Multi-Table SQLite Consistency:** Continue using transactions for order placement, courier assignment, and delivery.
3. **Past-Midnight Schedule Edge Cases:** Opening-hours logic checks both the current weekday interval and the previous weekday's overnight spillover.
4. **Open Release Items:** The open contract PR and missing release tag must be resolved before submission.

### Iteration 3 Plan
* **Non-cash Payments (`F-pay`):** Add Card and Wallet strategies with an external-gateway simulation.
* **Promotions and Discounts (`UC16`, `UC17`):** Apply promotion rules at checkout without changing order-line snapshots.
* **Ratings and Administration (`UC9`, `UC10`, `UC15`):** Add restaurant/courier ratings and administrator monitoring views.

---

## 6. Team Contributions

| Member (GitHub) | Role and Primary Deliverables |
| :--- | :--- |
| **Mesut (`MesutMG`)** | Composition root (`App`), `Customer`/`Cart`/`Order` rules (`BR-7`, `BR-11`, `BR-14`), three-tier architecture ([PR #143](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/pull/143)), integration and demo verification. |
| **Cihangir (`cihangiryaman`)** | Glossary, conceptual domain model (`D3`), `District` and `OpeningHours` (`BR-10`, `BR-12`), DCD and package diagram synchronization (`D4`, `D6`). |
| **İbrahim (`ibrahimkabadayi`)** | Vision (`D1`), repository boundaries, `Restaurant` menu and order processing (`BR-13`, `BR-17`), Iteration 2 report (`D10`). |
| **Ahmad (`AhmadAziizi`)** | Use-case model, SSDs and operation contracts (`D2`, `contracts.md`), `Courier` dispatch and lifecycle (`BR-15`, `BR-16`), DSDs (`D5`). |
| **Çağatay (`Ckatalay`)** | SQLite DAL (`DatabaseManager`, `Sqlite*Repository`, `docs/schema.sql`, `BR-18`), JUnit suite (`D8`), README and `docs/sample-run.txt` (`D7`). |
| **Ali Eren (`ashpynx`)** | FURPS+ specification (`supplementary-spec.md`), console menus (`CustomerMenu`, `OwnerMenu`, `CourierMenu`, `BR-9`), Javadoc and GRASP/SOLID audit (`D9`). |
