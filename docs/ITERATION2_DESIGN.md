## 3-Tier Package Structure (`ui -> domain <- dal`)

### edu.marmara.cse3063.foodflow.ui:

`App` (composition root) and console menus (`ConsoleUI`, `CustomerMenu`, `OwnerMenu`, `CourierMenu`). Depends only on `domain.models` (except `App`, which wires `dal` repositories into `domain.models` at startup). Menus (UI) never access `domain.repositories` directly; they invoke methods on `domain.models`, which handle persistence internally.
<hr>

### edu.marmara.cse3063.foodflow.domain.models:

Domain entities, value objects, and enums (`Customer`, `Cart`, `CartLine`, `Address`, `Restaurant`, `MenuItem`, `OpeningHours`, `Order`, `OrderLine`, `OrderStatus`, `Courier`, `District`). Encapsulate state, all Iteration 2 business rules (BR-1 to BR-17), and internal calls to `domain.repositories` to load and save aggregates.
<hr>

### edu.marmara.cse3063.foodflow.domain.repositories:

Repository interfaces (`IOrderRepository`, `IRestaurantRepository`, `ICourierRepository`, `ICustomerRepository`, `IDistrictRepository`).
<hr>

### edu.marmara.cse3063.foodflow.dal:

SQLite JDBC implementations (`Sqlite*Repository`), `DatabaseManager`, `JsonReferenceDataLoader`. Implements `domain.repositories` and enforces startup integrity checks (BR-18).
- **Deleted packages:** `application`, `domain.services`, `domain.dto` (all service logic migrated into `domain.models`; Mr. Yaman quoted: "There is a direct connection between `ui` and `domain.models`"), and `infrastructure` (replaced by `dal`).

---
---
---
---

## Updated Domain Models (`domain.models`)

### Seeder (owns Startup Reference Data Seeding)
	- static loader: IReferenceDataLoader
	- static restaurantRepo: IRestaurantRepository
	- static courierRepo: ICourierRepository
	+ static setDependencies(IReferenceDataLoader loader, IRestaurantRepository restaurantRepo, ICourierRepository courierRepo): void
	+ static seed(): void

Seeder.seed() executes on every startup to load districts, restaurants, and couriers one by one via IReferenceDataLoader

### Customer (owns Cart, PlaceOrder, CancelOrder)
	- email: String
	- name: String
	- address: Address
	- cart: Cart
	+ static setRepositories(ICustomerRepository customerRepo, IRestaurantRepository restaurantRepo, IOrderRepository orderRepo, IDistrictRepository districtRepo): void
	+ static findByEmail(String email): Optional<Customer>
	+ addItemToCart(String restaurantId, String itemId, int quantity, Clock clock): void
	+ placeOrder(String paymentMethod, Clock clock): Order
	+ cancelOrder(int orderId): void
	+ getOrders(): List<Order>

### Cart (owns Active Basket Items & Subtotal)
	- restaurantId: String
	- lines: List<CartLine>
	+ addItem(Restaurant restaurant, MenuItem item, int quantity): void
	+ getSubtotal(): double
	+ isEmpty(): boolean
	+ clear(): void

### CartLine (owns Item Selection & Line Total)
	- menuItem: MenuItem
	- quantity: int
	+ incrementQuantity(int delta): void
	+ getLineTotal(): double

### Address
	- street: String
	- district: String

### Restaurant (owns Menu Management & Owner Order Processing)
	- id: String
	- name: String
	- cuisine: String
	- district: String
	- ownerPin: String
	- minBasketAmount: double
	- openingHours: OpeningHours
	- menu: List<MenuItem>
	+ static setRepositories(IRestaurantRepository restaurantRepo, IOrderRepository orderRepo, ICourierRepository courierRepo, IDistrictRepository districtRepo): void
	+ static findAll(): List<Restaurant>
	+ static authenticateOwner(String restaurantId, String pin): Optional<Restaurant>
	+ isOpen(Clock clock): boolean
	+ addMenuItem(String name, String category, double price): MenuItem
	+ updateItemPrice(String itemId, double newPrice): void
	+ setItemAvailability(String itemId, boolean available): void
	+ acceptOrder(int orderId, int preparationMinutes, Clock clock): Optional<Courier>
	+ rejectOrder(int orderId, String reason): void
	+ markOrderAsReady(int orderId): void
	+ getOrders(): List<Order>

### MenuItem (owns Item Price & Availability State)
	- id: String
	- name: String
	- category: String
	- price: double
	- available: boolean
	+ updatePrice(double newPrice): void
	+ setAvailable(boolean available): void
	+ isAvailable(): boolean

### Courier (owns Status, Pickup, Delivery & Auto-Dispatch Matching)
	- id: String
	- name: String
	- district: String
	- pin: String
	- online: boolean
	- activeOrderId: Optional<Integer>
	+ static setRepositories(ICourierRepository courierRepo, IOrderRepository orderRepo, IDistrictRepository districtRepo): void
	+ static authenticate(String courierId, String pin): Optional<Courier>
	+ setOnlineStatus(boolean online): Optional<Order>
	+ pickUpOrder(int orderId): void
	+ deliverOrder(int orderId): Optional<Order>
	+ getAssignedTo(Order order): void
	+ getActiveJob(): Optional<Order>
	+ static assignBestCourier(int orderId, String restaurantDistrict): Optional<Courier>

### Order (owns State Machine, Price Snapshot & Fee Calculation)
	- id: int
	- customerEmail: String
	- restaurantId: String
	- deliveryAddress: Address
	- paymentMethod: String
	- lines: List<OrderLine>
	- status: OrderStatus
	- courierId: String
	- deliveryFee: double
	- preparationMinutes: int
	- placedAt: LocalDateTime
	- acceptedAt: LocalDateTime
	- rejectionReason: String
	+ accept(int preparationMinutes, Clock clock): void
	+ reject(String reason): void
	+ markReady(): void
	+ markPickedUp(String courierId): void
	+ markDelivered(): void
	+ cancel(): void
	+ assignCourier(String courierId): void
	+ getSubtotal(): double
	+ getTotal(): double

### OrderLine (owns Placement Price Snapshot)
	- itemName: String
	- unitPrice: double
	- quantity: int
	+ getLineTotal(): double

### District
	- name: String
	- distances: Map<String, Double>
	- sameDistrictKm: double
	+ getDistanceTo(String targetDistrict): double
	+ calculateDeliveryFeeTo(String targetDistrict): double

### OpeningHours
	- schedule: Map<DayOfWeek, TimeRange> // DayOfWeek mapped to (openingTime, closingTime)
	+ isOpen(Clock clock): boolean

---
---
---
---

## Repository Interfaces (`domain.repositories`)

### IReferenceDataLoader
	+ loadRestaurants(): Map<String, Restaurant>
	+ loadDistricts(): Map<String, District>
	+ loadCouriers(): List<Courier>

### ICourierRepository
	+ findById(String id): Optional<Courier>
	+ findAll(): List<Courier>
	+ save(Courier c): void

### IDistrictRepository
	+ findByName(String name): Optional<District>
	+ findAllAsMap(): Map<String, District>

### IOrderRepository
	+ findById(int orderId): Optional<Order>
	+ findByRestaurantId(String restaurantId): List<Order>
	+ findByCustomerEmail(String email): List<Order>
	+ findWaitingOrders(): List<Order>
	+ save(Order o): void

### IRestaurantRepository
	+ findById(String id): Optional<Restaurant>
	+ findAll(): List<Restaurant>
	+ save(Restaurant r): void

### ICustomerRepository
	+ findByEmail(String email): Optional<Customer>
	+ save(Customer c): void