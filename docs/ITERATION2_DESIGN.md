# Updated Domain Models
<hr>
Courier:

	-id: str
	-name: str
	-district: str
	-pin: str
	-online: bool
	-activeOrderId: Optional<:Integer>
District:

	-name: str
	-distanes: Map<str:double>
	-sameDistrictKm: double
OpeningHours:

	-schedule: Map<DayOfWeek, (openingTime, closingTime)>
	//don't mix this up, it is a map of day of weeks mapped to the range of open times
	-isOpen(java.time.Clock clock): bool
Order:

	-status: OrderStatus
	-courierId: str
	-deliveryFee: double
	-preperationMinutes: int
	-acceptedAt: java.time.LocalDateTime
	-placedAt: java.time.LocalDateTime
	-rejectionReason: str
CourierAssignmentService:

	-assignOrQueue(Order ordedr): Optional<:Courier>
	-assignWaitingOrderTo(Courier courier): Optional<:Order>

# Updated Services
<hr>
IOrderService:

	-placeOrder(str customer_email, java.time.Clock clock): OrderDto
	-acceptOrder(str restaurantId, int orderId, int preperationMinutes, java.time.Clock clock): OrderDto
	-rejectOrder(str restaurantId, int orderId, str reason): void
	-markOrderAsReady(str restaurantId, int ordedrId): void
	-cancelOrder(str customer_email, int orderId): void
	-getRestaurantOrders(str restaurantId): List<:OrderDto>
IRestaurantService:

	-addMenuItem(str restaurantId, str name, str category, double price): MenuItemDto
	-updateItemPrice(str restaurantId, str itemId, double newPrice): void
	-setItemAvailabiliry(str restaurantId, str itemId, bool available): void
	-authenticateOwner(str restaurantId, str pin): bool
	-listRestaurants(java.time.Clock clock): List<:RestaurantDto>
ICourierService:

	-setOnlineStatus(str courierId, bool online): void
	-pickUpOrder(str courierId, int orderId): void
	-deliverOrder(str courierId, int orderId): void
	-authenticateCourier(str courierId, str pin): bool
	-getActiveJob(str courierId): Optional<:OrderDto>


# Repositories
<hr>
ICourierRepository:

	-findbyId(str id): Optional<:Courier>
	-findall(): List<:Courier>
	-save(Courirer c): void
IDistrictRepository:

	-getDistanceKm(str fromDistrict, str toDistrict): double
IOrderRepository:

	-findByRestaurantId(str): List<:Order>
	-findWaitingOrders(): List<:Order>
IRestuarantRepository:

	-save(Restaurant r): void

May-Help-Reading:

https://www.c-sharpcorner.com/blogs/solid-principles-srp-ocp-lsp-isp-dip-in-software-design
https://ebrary.net/73441/computer_science/design_class_diagram
