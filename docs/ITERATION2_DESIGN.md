## 3-Tier Package Structure (`ui -> domain <- dal`)

### edu.marmara.cse3063.foodflow.ui:

`App` (composition root) and console menus (`ConsoleUI`, `CustomerMenu`, `OwnerMenu`, `CourierMenu`). Depends only on `domain`.
<hr>

### edu.marmara.cse3063.foodflow.domain.models:

Entities, value objects, enums (`Courier`, `District`, `OpeningHours`, `Order`, `OrderLine`, `OrderStatus`, `Restaurant`, `MenuItem`, `Customer`, `Cart`).
<hr>

### edu.marmara.cse3063.foodflow.domain.services:

Application & domain services (`IOrderService`, `OrderService`, `IRestaurantService`, `RestaurantService`, `ICourierService`, `CourierService`, `CourierAssignmentService`).
<hr>

### edu.marmara.cse3063.foodflow.domain.dto:

Data transfer objects (`OrderDto`, `MenuItemDto`, `RestaurantDto`, `CartDto`, etc.).
<hr>

### edu.marmara.cse3063.foodflow.domain.repositories:

Repository interfaces (`IOrderRepository`, `IRestaurantRepository`, `ICourierRepository`, `ICustomerRepository`, `IDistrictRepository`).
<hr>

### edu.marmara.cse3063.foodflow.dal:

SQLite JDBC implementations (`Sqlite*Repository`), `DatabaseManager`, `JsonReferenceDataLoader`. Implements `domain.repositories`.
- **Deleted packages:** `application` (absorbed into `domain`) and `infrastructure` (replaced by `dal`).

---
---
---
---

## Updated Domain Models (`domain.models`)

Courier:

	- id: String
	- name: String
	- district: String
	- pin: String
	- online: boolean
	- activeOrderId: Optional<Integer>

District:

	- name: String
	- distances: Map<String, Double>
	- sameDistrictKm: double

OpeningHours:

	- schedule: Map<DayOfWeek, TimeRange> // DayOfWeek mapped to (openingTime, closingTime)
	+ isOpen(java.time.Clock clock): boolean

Order:

	- status: OrderStatus
	- courierId: String
	- deliveryFee: double
	- preparationMinutes: int
	- acceptedAt: java.time.LocalDateTime
	- placedAt: java.time.LocalDateTime
	- rejectionReason: String

---
---
---
---


## Updated Services (`domain.services`)

CourierAssignmentService:

	+ assignOrQueue(Order order): Optional<Courier>
	+ assignWaitingOrderTo(Courier courier): Optional<Order>

IOrderService:

	+ placeOrder(String customerEmail, java.time.Clock clock): OrderDto
	+ acceptOrder(String restaurantId, int orderId, int preparationMinutes, java.time.Clock clock): OrderDto
	+ rejectOrder(String restaurantId, int orderId, String reason): void
	+ markOrderAsReady(String restaurantId, int orderId): void
	+ cancelOrder(String customerEmail, int orderId): void
	+ getRestaurantOrders(String restaurantId): List<OrderDto>

IRestaurantService:

	+ addMenuItem(String restaurantId, String name, String category, double price): MenuItemDto
	+ updateItemPrice(String restaurantId, String itemId, double newPrice): void
	+ setItemAvailability(String restaurantId, String itemId, boolean available): void
	+ authenticateOwner(String restaurantId, String pin): boolean
	+ listRestaurants(java.time.Clock clock): List<RestaurantDto>

ICourierService:

	+ setOnlineStatus(String courierId, boolean online): void
	+ pickUpOrder(String courierId, int orderId): void
	+ deliverOrder(String courierId, int orderId): void
	+ authenticateCourier(String courierId, String pin): boolean
	+ getActiveJob(String courierId): Optional<OrderDto>

---
---
---
---

## Repository Interfaces (`domain.repositories`)

ICourierRepository:

	+ findById(String id): Optional<Courier>
	+ findAll(): List<Courier>
	+ save(Courier c): void

IDistrictRepository:

	+ getDistanceKm(String fromDistrict, String toDistrict): double

IOrderRepository:

	+ findByRestaurantId(String restaurantId): List<Order>
	+ findWaitingOrders(): List<Order>

IRestaurantRepository:

	+ save(Restaurant r): void

May-Help-Reading:

https://www.c-sharpcorner.com/blogs/solid-principles-srp-ocp-lsp-isp-dip-in-software-design
https://ebrary.net/73441/computer_science/design_class_diagram
