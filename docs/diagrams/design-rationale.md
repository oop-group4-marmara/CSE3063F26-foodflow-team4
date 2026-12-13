
# Iteration 2 Architecture & Design Rationale

## 1. Three-Tier Architecture & Tier Responsibilities (`ui -> domain <- dal`)
FoodFlow enforces a strict three-tier dependency structure where both outer tiers depend inward on Domain:

**Presentation Tier (UI):**
Contains `App`, console controllers (`ConsoleUI`, `CustomerMenu`, `OwnerMenu`, `CourierMenu`), `InputHelper`, and `AuditLogger`. UI classes depend on `domain.models`. Menus parse console input, invoke methods directly on domain models, read entity getters to format output, and log operations.

**Domain Tier (Domain):**
Divided into `domain.models` and `domain.repositories`. It doens't contain any imports from UI, DAL, JDBC, or JSON libraries, keeping all business rules completely isolated from I/O and storage concerns.

**Data Access Tier (DAL):**
Contains `DatabaseManager`, `JsonReferenceDataLoader`, `JsonDistrictRepository`, and `Sqlite*Repository` implementations. It implements `domain.repositories`, handles manual JDBC `PreparedStatement` queries and transactions, and enforces startup schema and foreign-key integrity checks (BR-18).

## 2. Domain Models
All application services and Data Transfer Objects (DTOs) from Iteration 1 were removed in favor of a **Rich Domain Model** aligned with GRASP **Information Expert** and **Creator**:

**Encapsulated Rules & Persistence Calls:**
Domain entities hold both state and the business rules that govern them, calling `domain.repositories` internally to load and save aggregates. `Customer` manages `Cart`/`CartLine` additions, `Order` creation with immutable `Address`/`OrderLine` snapshots, and cancellations (`BR-1` to `BR-11`, `BR-17`); `District` calculates road-distance fees (`BR-12`); `Restaurant` governs menu updates and order acceptance (`BR-13`, `BR-17`); `Order` enforces state transitions (`BR-14`); and `Courier` handles status toggling, pickup/delivery preconditions, and FIFO auto-dispatch (`BR-15`, `BR-16`).

**Direct UI -> domain.models Connection:** Because UI and Domain run in-process, DTOs added unnecessary mapping overhead. Menus read state directly via entity getters while all mutations remain guarded inside domain methods.

## 3. Dependency Inversion Principle (DIP)
To prevent Domain from depending on SQLite or JSON libraries, `domain.repositories` defines six contracts: `ICustomerRepository`, `IRestaurantRepository`, `IOrderRepository`, `ICourierRepository`, `IDistrictRepository`, and `IReferenceDataLoader`. The DAL package implements these interfaces, inverting the compile-time dependency arrow (`dal -> domain`). Domain rules can therefore be unit-tested in memory without a database, and storage implementations can change without touching domain logic.

## 4. Startup, wiring and time

App is the composition root. It reads restaurants, districts and couriers through JsonReferenceDataLoader. On first launch, DatabaseManager creates and seeds a temporary SQLite database, checks it and moves it into place. On later launches, App checks the saved database and restores the menu, customers and orders. Reapplying the initial menu would erase owner changes.

App binds repositories to Customer, Restaurant and Courier and supplies a clock to the console and audit logger. The optional --time argument shifts the starting time while the clock keeps running. Static repository bindings limit the process to one configuration at a time.

## 5. Consistent checkout and dispatch

Customer refreshes cart lines by item ID. Order copies the current name and price only after checking availability. This separates a mutable cart from an immutable receipt. Courier selects the nearest eligible driver. The order repository writes the affected orders and courier on one connection, so a failed update cannot leave a job on only one side of the assignment.
