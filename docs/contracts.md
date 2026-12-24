# FoodFlow operation contracts · Iteration 3 (D1)

**Change log (I2 → I3).** CO1–CO8 now pair console commands with HTTP requests and distinguish each service's saved changes. This matters when a reply is lost after another service has already committed. CO9 and CO10 cover identification and browsing so the customer ID and district used for cart pricing are explicit.

## Reading the contracts

Each system sequence diagram (SSD) shows an actor interacting with FoodFlow as one system. The first line of each request names the system event for the [use case](use-cases.md) step. The second gives the console client's HTTP request. The [service design](service-decomposition.md#http-calls) covers calls between services.

| Actor | Use case and SSD | Contracts | API |
| --- | --- | --- | --- |
| Customer | [UC1–UC4 · Identify customer, browse, filter and view menu](diagrams/ssd-browse-restaurants.puml) | CO9, CO10 | [Ordering](api/ordering.md#customers-and-browsing) |
| Customer | [UC5 · Manage cart](diagrams/ssd-manage-cart.puml) | CO1 | [Ordering](api/ordering.md#cart-and-checkout) |
| Customer | [UC6–UC8 · Place, view and cancel orders](diagrams/ssd-place-order.puml) | CO2, CO3 | [Ordering](api/ordering.md#cart-and-checkout) |
| Owner | [UC11 · Manage menu](diagrams/ssd-manage-menu.puml) | CO4 | [Catalog](api/catalog.md#owner-operations) |
| Owner | [UC12 · Process orders](diagrams/ssd-process-order.puml) | CO5, CO6 | [Ordering](api/ordering.md#owner-and-delivery-operations) |
| Courier | [UC13–UC14 · Change availability and show active order](diagrams/ssd-courier-operations.puml) | CO7 | [Delivery](api/delivery.md#couriers) |
| Courier | [UC14 · Pick up and deliver](diagrams/ssd-deliver-order.puml) | CO8 | [Delivery](api/delivery.md#jobs) |

- `{id}` identifies the customer, restaurant, order or courier named by the preceding path segment. Braces after a path list JSON body fields. A trailing `?` marks an optional query parameter. The client takes IDs from the current session or the selected resource.
- **Persistence (BR-18).** Catalog (8001), Ordering (8002) and Delivery (8003) each save and restore their own data. Reads leave business state unchanged. A 204 response has no body.
- **Refusals (BR-9).** The client shows one actionable message from `detail` and returns to the prompt. Invalid input gives 400, a missing or out-of-scope resource 404 and a state conflict 409. A dependency timeout or connection failure gives 503. The caller saves no local change on refusal, except for the stale job cleanup in CO8.
- **Concurrent changes (BR-14).** A status change succeeds only if the stored status still matches the required starting state. A competing change wins over a stale write, which returns 409. Refresh before trying again.

## Customer

### CO9 · Identify the customer (UC1)

**Preconditions (BR-8).** Registration requires a name, a unique valid e-mail and an `address` with a `street` and a known `district`. Ordering trims and lowercases e-mail for both commands.

| System event | Request | Postconditions |
| --- | --- | --- |
| `registerCustomer(name, email, address)` | `POST /customers` `{name, email, address}` | 201 `Customer`. A customer with a unique e-mail, delivery address and empty cart exists. |
| `loginCustomer(email)` | `POST /customers/login` `{email}` | 200 `Customer`. The existing customer and their saved cart and orders remain linked. |

Both commands select the returned `customerId` for later requests. **Change customer** returns to identification. A duplicate registration gives 409 and an unknown e-mail at login gives 404.

### CO10 · Browse restaurants and view a menu (UC2–UC4)

**Precondition.** The customer is identified. Ordering uses the customer's address to calculate the delivery fee (BR-12).

| System event | Request | Postconditions |
| --- | --- | --- |
| `listRestaurants(cuisine?, district?)` | `GET /customers/{id}/restaurants` | 200 `Restaurant[]`. Each match includes its opening status, minimum basket and fee. An empty list means no matches. |
| `viewMenu(restaurantId)` | `GET /customers/{id}/restaurants/{restaurantId}/menu` | 200 `Menu`. The customer sees the restaurant, fee and items grouped by category, including unavailable items. |

**Filter restaurants** applies both supplied filters as case-insensitive substrings. **Clear filters** repeats the list request without them. A closed restaurant remains visible (BR-10). Either read can return 503 if Catalog is unavailable.

### CO1 · Manage cart (UC5)

**Preconditions.** The cart belongs to the identified customer. An addition requires an open restaurant, an available menu item and an empty cart or one from the same restaurant. A quantity change or removal requires an existing line. The submitted and resulting quantities must each be integers from 1 to 20 (BR-1–BR-3, BR-10, BR-17).

| System event | Request | Postconditions |
| --- | --- | --- |
| `addItem(restaurantId, itemId, quantity)` | `POST /customers/{id}/cart/items` `{restaurantId, itemId, quantity}` | 200 `Cart`. The first line links the cart to the restaurant. A new item creates one line. A repeat increases that line's quantity. |
| `viewCart()` | `GET /customers/{id}/cart` | 200 `Cart`. The customer sees current prices, availability, line totals, subtotal, fee and total. |
| `changeQuantity(itemId, quantity)` | `PATCH /customers/{id}/cart/items/{itemId}` `{quantity}` | 204. The given quantity replaces the count on the existing line. |
| `removeItem(itemId)` | `DELETE /customers/{id}/cart/items/{itemId}` | 204. The selected line is gone. Removing the last line releases the restaurant. |
| `clearCart()` | `DELETE /customers/{id}/cart` | 204. All lines and the restaurant link are gone. |

**Amounts (BR-5, BR-12).** Each line total equals unit price × quantity. The subtotal sums the lines. The total adds the fee of `15.00 + 7.00 × ceil(km)` TL from the restaurant to the delivery district, using `sameDistrictKm` within a district. An empty cart has zero amounts.

**Refusals.** A quantity outside the range gives 400. A missing item or line gives 404. Adding an unavailable item, mixing restaurants or adding from a closed restaurant gives 409. Adding an item and viewing a non-empty cart both require Catalog and can return 503. Changing a count, removing a line and clearing the cart still work during that outage.

### CO2 · Place order (UC6)

**Preconditions (BR-2, BR-4, BR-10, BR-11, BR-17).** The customer has an address and a non-empty cart from one open restaurant. Every item is available. The subtotal at current prices meets or exceeds the minimum basket before the fee.

**Place order** previews the cart with `viewCart()` (CO1). Declining leaves it intact. Confirmation sends `placeOrder()` as `POST /customers/{id}/orders` without a body. Ordering checks opening hours, prices and availability again.

**Postconditions · 201 `Receipt` (BR-5–BR-7, BR-12, BR-18).**

1. The customer has a new `PLACED` order. Its `orderId` exceeds every previously issued number, including after restart. The receipt records `placedAt` and `CASH_ON_DELIVERY`.
2. The order holds copies of the restaurant ID, name and district, the delivery address and each item's ID, name, current unit price and quantity. Line totals, subtotal, delivery fee and total are fixed at placement using the amounts defined in CO1. Later menu changes leave the receipt intact.
3. Ordering saves the order and lines and empties the cart, including its restaurant link, in one transaction.

**Refusals.** A missing customer, restaurant or item gives 404. An empty cart, missing address, closed restaurant, unavailable item or low subtotal gives 409. If Catalog does not answer, Ordering returns 503. In each case the cart remains intact and no order is created.

### CO3 · My orders and cancellation (UC6 extension 7a, UC7–UC8)

**Preconditions.** The customer is identified. Only the customer who placed an order can cancel it, and only while it is `PLACED` (BR-13, BR-14).

| System event | Request | Postconditions |
| --- | --- | --- |
| `listMyOrders()` | `GET /customers/{id}/orders` | 200 `OrderView[]` in increasing order number, possibly empty. Each entry includes its receipt, current status, any rejection reason and courier ID if assigned. |
| `cancelOrder(orderId)` | `POST /orders/{id}/cancel` `{customerId}` | 200 `Status`. The order is now `CANCELLED`, a final state. |

Only orders that reached acceptance require a courier lookup. This includes later assignments and completed jobs. Those lookups can give 503 if Delivery is unavailable. Cancellation gives 404 outside the customer's orders and 409 if the order has left `PLACED`.

## Restaurant owner

### CO4 · Sign in and manage the menu (UC11)

**Preconditions.** Catalog verifies the restaurant ID and PIN at login. Catalog checks `X-Restaurant-Id` against the restaurant in the path only for menu writes (`POST` and `PATCH`). **Show menu** uses the same `GET` that Ordering calls for customer menus. This read requires no owner header. New items need a non-blank name and category. Prices must be positive. An edit targets an item on that restaurant's menu.

| System event | Request | Postconditions |
| --- | --- | --- |
| `loginOwner(restaurantId, pin)` | `POST /owners/login` `{restaurantId, pin}` | 200 `Owner`. The client has the restaurant ID and name. |
| `showMenu()` | `GET /restaurants/{id}/menu` | 200 `Menu`. The owner sees items by category with current prices and availability. |
| `addMenuItem(name, category, price)` | `POST /restaurants/{id}/menu` `{name, category, price}` | 201 `Item`. The restaurant has a new available item with the next free item ID. |
| `updateItemPrice(itemId, price)` | `PATCH /restaurants/{id}/menu/{itemId}` `{price}` | 200 `Item`. The item's price is now `price`. |
| `setItemAvailability(itemId, available)` | `PATCH /restaurants/{id}/menu/{itemId}` `{available}` | 200 `Item`. Availability equals the requested value, even if it was already set. |

Catalog saves live values for later menu reads, cart refreshes and checkout. Placed orders keep their snapshots (BR-7, BR-17).

**Refusals.** A blank or incorrect restaurant ID or PIN at login gives 400. Blank menu fields, an empty update or a non-positive price also give 400 (BR-1). A missing restaurant, missing item or scope mismatch during menu management gives 404.

### CO5 · List open orders, accept or reject (UC12)

**Preconditions.** The owner is signed in for this restaurant (CO4). Ordering checks `X-Restaurant-Id` on every owner request in CO5 and CO6. Only a `PLACED` order of that restaurant can be accepted or rejected. Acceptance requires 5–90 whole minutes and rejection requires a non-blank reason (BR-13, BR-14).

| System event | Request | Postconditions |
| --- | --- | --- |
| `listOpenOrders(status?)` | `GET /restaurants/{id}/orders` | 200 `OrderView[]`. By default the owner sees `PLACED`, `ACCEPTED`, `READY` and `PICKED_UP` orders. Each entry includes its lines, total and delivery district. |
| `acceptOrder(orderId, prepMinutes)` | `POST /orders/{id}/accept` `{prepMinutes}` | 200 `Acceptance`. Ordering records `ACCEPTED`, `prepMinutes` and `acceptedAt`. The reply includes the assigned `courierId` or null for a waiting order. |
| `rejectOrder(orderId, reason)` | `POST /orders/{id}/reject` `{reason}` | 200 `Status`. Ordering records the reason and the final state `REJECTED`. Rejection makes no dispatch request. |

**Dispatch (BR-15, BR-16).** Delivery assigns the nearest online courier without a job, measured from their current district to the restaurant. The lowest courier ID breaks ties. With no eligible courier, Delivery queues the order. Either reply permits Ordering to save acceptance.

**Refusals and recovery.** An invalid `status` filter on the order list returns 400. Invalid minutes or a blank reason also give 400. An unknown or out-of-scope order gives 404. An order outside `PLACED` gives 409, including when a concurrent change wins.

If Delivery does not answer, Ordering returns 503 without saving acceptance or preparation details. The owner can refresh with `GET /restaurants/{id}/orders?status=PLACED`, which needs no courier lookup. Retry only if still `PLACED`, using the same order ID so Delivery reuses any existing job or queue entry. The unfiltered list can return 503 when an assignment lookup is needed.

### CO6 · Mark order ready (UC12)

**Preconditions.** The signed-in owner has an `ACCEPTED` order for this restaurant. The order may still be waiting for a courier.

**Event.** `markOrderAsReady(orderId)` sends `POST /orders/{id}/ready` without a body.

**Postconditions.** 200 `Status`. Ordering records `READY` (BR-14). The assignment or queue position is unchanged.

**Refusals.** An unknown or out-of-scope order gives 404. Any starting state other than `ACCEPTED` gives 409.

## Courier

### CO7 · Sign in, change availability and show the active order (UC13–UC14)

**Preconditions.** Delivery verifies the courier ID and PIN at login. Later requests use that courier's ID. Only an offline courier can go online. Only an online courier with no active job can go offline (BR-16).

| System event | Request | Postconditions |
| --- | --- | --- |
| `loginCourier(courierId, pin)` | `POST /couriers/login` `{courierId, pin}` | 200 `Courier`. The courier sees their name, district, online state and `currentOrderId` if assigned. |
| `goOnline()` | `POST /couriers/{id}/online` | 200 `Courier`. The courier is online and takes the oldest waiting order, if any. Otherwise `currentOrderId` is null. |
| `goOffline()` | `POST /couriers/{id}/offline` | 200 `Courier`. The courier is offline and ineligible for assignments. |
| `showActiveOrder()` | `GET /couriers/{id}/job` | 200 `CurrentJob`. An idle courier sees `job = null`. An assigned courier sees the job, order status, restaurant and delivery address. |

For an `ASSIGNED` job, **Show active order** displays `orderStatus`. The courier waits while the order is `ACCEPTED` and can pick it up when it is `READY`. If the status is `CANCELLED` or `REJECTED`, the courier must attempt pick-up to clear the stale job (CO8) before going offline or receiving another assignment.

Login, availability changes and an empty job lookup work while Ordering is down.

**Refusals.** A wrong PIN gives 400 and an unknown courier gives 404. Repeating the current online state or going offline with a job gives 409. For an active job, an order lookup refusal gives 409 and an unavailable Ordering service gives 503.

### CO8 · Pick up and deliver (UC14)

**Preconditions for a new transition.** The signed-in, online courier holds the order as their active job. Pick-up requires an `ASSIGNED` job and a `READY` order. Delivery requires both to be `PICKED_UP` (BR-14, BR-16).

| System event | Request | Postconditions |
| --- | --- | --- |
| `pickUpOrder(orderId)` | `POST /couriers/{id}/pickup/{orderId}` | 200 `Job`. The order and job are `PICKED_UP`. The same courier holds the job and the job records `pickedUpAt`. |
| `deliverOrder(orderId)` | `POST /couriers/{id}/deliver/{orderId}` | 200 `Job`. The order and job are `DELIVERED`, a final state. The job records `deliveredAt` and remains in assignment history. |

**After delivery (BR-15, BR-16).** Delivery releases the completed job, moves the courier to the delivery district and assigns the oldest waiting order if one exists. It saves these changes together. The reply describes the completed job. **Show active order** reveals the next job or an idle courier.

**Refusals and recovery.**

- A missing courier or order gives 404. Another courier's job, a waiting order or an invalid transition gives 409. An early pick-up leaves the assignment intact.
- If Ordering does not answer, Delivery returns 503 without saving local changes. Repeating the same request returns 200 if the job already has the target status. If only Ordering committed, Delivery confirms that status and finishes its local changes once.
- **Stale job exception.** Cancellation or rejection can win while acceptance waits for dispatch. On a refused pick-up, if Ordering confirms `CANCELLED` or `REJECTED`, Delivery removes the stale job, frees the courier and offers the oldest waiting order. The courier receives 409 explaining the removal.
