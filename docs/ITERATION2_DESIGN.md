## 3-Tier Package Structure (`ui -> domain <- dal`)

### edu.marmara.cse3063.foodflow.ui:

`App` (composition root) and console menus (`ConsoleUI`, `CustomerMenu`, `OwnerMenu`, `CourierMenu`). Depends only on `domain` (`domain.models`, `domain.repositories`). Loads aggregates via `domain.repositories`, invokes domain methods on models, and saves changes back via `domain.repositories`.
<hr>

### edu.marmara.cse3063.foodflow.domain.models:

Domain entities, value objects, and enums (`Customer`, `Cart`, `Restaurant`, `MenuItem`, `OpeningHours`, `Order`, `OrderLine`, `OrderStatus`, `Courier`, `District`). Encapsulate both state and all Iteration 2 business rules (BR-7, BR-10 to BR-17).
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

### Customer (owns Cart, PlaceOrder, CancelOrder)
	- email: String
	- name: String
	- district: String
	- cart: Cart
	+ addItemToCart(Restaurant restaurant, String itemId, int quantity, Clock clock): void
	+ placeOrder(Restaurant restaurant, District restaurantDistrict, Clock clock): Order
	+ cancelOrder(Order order): void

### Restaurant (owns Menu Management & Owner Order Processing)
	- id: String
	- name: String
	- district: String
	- ownerPin: String
	- minBasketAmount: double
	- openingHours: OpeningHours
	- menu: List<MenuItem>
	+ authenticateOwner(String pin): boolean
	+ isOpen(Clock clock): boolean
	+ addMenuItem(String name, String category, double price): MenuItem
	+ updateItemPrice(String itemId, double newPrice): void
	+ setItemAvailability(String itemId, boolean available): void
	+ acceptOrder(Order order, int preparationMinutes, List<Courier> allCouriers, Map<String, District> districts, Clock clock): Optional<Courier>
	+ rejectOrder(Order order, String reason): void
	+ markOrderAsReady(Order order): void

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
	+ authenticate(String pin): boolean
	+ setOnlineStatus(boolean online, List<Order> waitingOrders): Optional<Order>
	+ pickUpOrder(Order order): void
	+ deliverOrder(Order order, List<Order> waitingOrders): Optional<Order>
	+ assignTo(Order order): void
	+ static assignBestCourier(Order order, String restaurantDistrict, List<Courier> allCouriers, Map<String, District> districts): Optional<Courier>

### Order (owns State Machine, Price Snapshot & Fee Calculation)
	- id: int
	- customerEmail: String
	- restaurantId: String
	- deliveryDistrict: String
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

### ICourierRepository
	+ findById(String id): Optional<Courier>
	+ findAll(): List<Courier>
	+ save(Courier c): void

### IDistrictRepository
	+ findByName(String name): Optional<District>
	+ findAllAsMap(): Map<String, District>
	+ getDistanceKm(String fromDistrict, String toDistrict): double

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