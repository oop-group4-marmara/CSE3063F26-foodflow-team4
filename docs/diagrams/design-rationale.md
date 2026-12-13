
# Iteration 2 Architecture & Design Rationale

## 1. Three-Tier Architecture & Tier Responsibilities (`ui -> domain <- dal`)
FoodFlow enforces a strict three-tier dependency structure where both outer tiers depend inward on Domain:

**Presentation Tier (UI):**
Contains `App`, console controllers (`ConsoleUI`, `CustomerMenu`, `OwnerMenu`, `CourierMenu`), `InputHelper`, and `AuditLogger`. UI classes depend on `domain.models`. Menus parse console input, invoke methods directly on domain models, read entity getters to format output, and log operations.

**Domain Tier (Domain):**
Divided into `domain.models` and `domain.repositories`. It doesn't contain any imports from UI, DAL, JDBC, or JSON libraries, keeping all business rules completely isolated from I/O and storage concerns.

**Data Access Tier (DAL):**
Contains `DatabaseManager`, `JsonReferenceDataLoader`, `JsonDistrictRepository`, and `Sqlite*Repository` implementations. It implements `domain.repositories`, handles manual JDBC `PreparedStatement` queries and transactions, and enforces startup schema and foreign-key integrity checks (BR-18).

## 2. Domain Models
All application services and Data Transfer Objects (DTOs) from Iteration 1 were removed in favor of a **Rich Domain Model** aligned with GRASP **Information Expert** and **Creator**:

**Encapsulated Rules & Persistence Calls:**
Domain entities hold both state and the business rules that govern them, calling `domain.repositories` internally to load and save aggregates. `Customer` manages `Cart`/`CartLine` additions, `Order` creation with immutable `Address`/`OrderLine` snapshots, and cancellations (`BR-1` to `BR-11`, `BR-17`); `District` calculates road-distance fees (`BR-12`); `Restaurant` governs menu updates and order acceptance (`BR-13`, `BR-17`); `Order` enforces state transitions (`BR-14`); and `Courier` handles status toggling, pickup/delivery preconditions, and FIFO auto-dispatch (`BR-15`, `BR-16`).

**Direct UI -> domain.models Connection:** Because UI and Domain run in-process, DTOs added unnecessary mapping overhead. Menus read state directly via entity getters while all mutations remain guarded inside domain methods.

## 3. Dependency Inversion Principle (DIP)
To prevent Domain from depending on SQLite or JSON libraries, `domain.repositories` defines six contracts: `ICustomerRepository`, `IRestaurantRepository`, `IOrderRepository`, `ICourierRepository`, `IDistrictRepository`, and `IReferenceDataLoader`. The DAL package implements these interfaces, inverting the compile-time dependency arrow (`dal -> domain`). Domain rules can therefore be unit-tested in memory without a database, and storage implementations can change without touching domain logic.

## 4. Startup Seeding (`Seeder`), Wiring & `--time` Clock Injection
1. **Startup Seeding (`Seeder`):** To keep UI completely decoupled from DAL, `Seeder` resides in `domain.models` and depends on `IReferenceDataLoader`. At startup, `App` invokes `Seeder.seed()`, which calls `loadDistricts()`, `loadRestaurants()`, and `loadCouriers()` sequentially and saves initial aggregates via repositories. Unlike seeders that skip non-empty databases, `Seeder.seed()` runs on every application launch because each run initializes cleanly before runtime persistence takes over.
2. **Dependency Wiring:** Repository and loader implementations (`Sqlite*Repository`, `JsonDistrictRepository`, `JsonReferenceDataLoader`) are bound to the static repository fields of `Customer`, `Restaurant`, `Courier`, and `Seeder` at startup so UI never references DAL.
3. **Deterministic `--time` Clock Injection:** `App.parseClock(args)` checks for `--time=YYYY-MM-DDTHH:MM` and provides either a fixed or system `java.time.Clock` to domain methods, keeping opening-hours checks, order timestamps, and FIFO dispatch deterministic in tests and demos.
