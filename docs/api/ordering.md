# Ordering API · Iteration 3 (D3)

**FastAPI · port 8002** · [Service boundaries](../service-decomposition.md) · [Python DCD](../diagrams/dcd-ordering.puml) · [Design audit](../diagrams/design-audit.md) · [Requirements](../supplementary-spec.md#f-functionality)

**Change log (I2 → I3).** HTTP requests replace console calls to Java objects. Ordering owns customer and cart data, order numbers, receipts, status and the district distances used for fees. It asks Catalog for current menus and opening status and Delivery for assignments so that neither service needs access to another database.

## How to read the tables

- Send UTF-8 JSON. Each `In` type is a Pydantic request body. Braces list the required JSON fields, including single-field bodies. A dash means no body. Names in the success column refer to the [JSON fields](#json-fields) below.
- In a customer path, `{id}` is the positive integer `customerId` returned on registration or lookup. Numeric path IDs contain digits only and must be between 1 and 2⁶³ − 1. Restaurant IDs match `R[0-9]+` and item IDs match `R[0-9]+-[0-9]+`. E-mail remains the unique, case-insensitive identity. In restaurant and order paths, `{id}` is a restaurant ID such as `R01` or a positive integer order number respectively.
- The client uses the restaurant ID returned by Catalog's owner PIN login. It sends that ID as `X-Restaurant-Id` on **all owner requests**. Ordering checks that scope against the path or stored order. The header identifies the restaurant in the trusted console flow. Catalog alone verifies the PIN.
- A refusal returns `{"detail":"…"}` with one actionable message. **400** covers malformed input on every route (including FastAPI validation errors), **404** a missing or out-of-scope resource, **409** a conflict with current state and **503** an unavailable dependency. The tables identify specific failures. Refusals leave local state unchanged.
- Route functions parse the request, call the domain and map the result. Middleware logs requests and refusals in `logs/ordering.log` using the route, outcome and reason. Omit customer data and request bodies.

## Customers and browsing

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/customers` | `RegistrationIn` `{name, email, address}` | 201 `Customer` | 400 invalid name, e-mail or address, 409 duplicate e-mail |
| POST | `/customers/login` | `LoginIn` `{email}` | 200 existing `Customer` | 400 invalid e-mail, 404 unknown customer |
| GET | `/customers/{id}/restaurants` | Optional query `cuisine`, `district` | 200 `Restaurant[]` with fees, possibly `[]` | 400 invalid filter, 404 customer, 503 Catalog |
| GET | `/customers/{id}/restaurants/{restaurantId}/menu` | — | 200 `Menu` grouped by category | 400 invalid ID, 404 customer or restaurant, 503 Catalog |

Trim and lowercase e-mail before lookup or registration. Validate name, e-mail (including `@`), street and district at registration. A district must exist in Ordering's distance data. Catalog applies both filters when supplied and marks closed restaurants and unavailable items. Ordering adds the fee to the customer's district (F-1–F-5, BR-8, BR-9, BR-12).

## Cart and checkout

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| GET | `/customers/{id}/cart` | — | 200 `Cart` at current prices | 400 invalid ID, 404 customer or missing menu data, 503 Catalog for a non-empty cart |
| POST | `/customers/{id}/cart/items` | `AddItemIn` `{restaurantId, itemId, quantity}` | 200 updated `Cart` | 400 invalid ID or quantity (including a merged line above 20), 404 customer, restaurant or item, 409 closed, unavailable or different restaurant, 503 Catalog |
| PATCH | `/customers/{id}/cart/items/{itemId}` | `QuantityIn` `{quantity}` sets the new count | 204 | 400 invalid ID or quantity, 404 customer or line |
| DELETE | `/customers/{id}/cart/items/{itemId}` | — | 204 removes the line | 400 invalid ID, 404 customer or line |
| DELETE | `/customers/{id}/cart` | — | 204 empties the cart | 400 invalid ID, 404 customer |
| POST | `/customers/{id}/orders` | — | 201 `Receipt` with status `PLACED` | 400 invalid ID, 404 customer, restaurant or item, 409 empty cart, missing address, closed, unavailable or below minimum, 503 Catalog |
| GET | `/customers/{id}/orders` | — | 200 `OrderView[]` in ascending order number | 400 invalid ID, 404 customer or unknown assignment, 503 Delivery if a lookup is needed |
| POST | `/orders/{id}/cancel` | `CancelIn` `{customerId}` | 200 `Status` · `CANCELLED` | 400 invalid ID, 404 outside customer's orders, 409 no longer `PLACED` |

**Cart (F-6–F-10, F-18, BR-1–BR-3, BR-5).** A cart holds items from one restaurant. On add, `Shopping._open_menu` checks with Catalog that the restaurant is open and fetches its menu. `Cart.add_item` requires an available item and merges repeats into one line. Both the submitted quantity and the resulting line quantity must be integers from 1 to 20. A quantity edit changes only the count. Viewing a non-empty cart refreshes prices and shows unavailable items. Removing the last line releases the restaurant. An empty cart has no restaurant, no lines and zero amounts. A customer can remove an unavailable item even while Catalog is offline.

**Place order (F-11–F-14, F-18, F-21–F-22, BR-4–BR-7, BR-11–BR-12, BR-17–BR-18)**

1. `Shopping.place_order` loads a copy of the customer and refuses an empty cart. It gets the time once, calls `_open_menu` and calculates the fee with `District.delivery_fee_to`.
2. `Customer.place_order` calls `Order.from_cart` first. It checks the address and cart, looks up each item in the live menu and refuses missing or unavailable items. The new order holds a copy of the restaurant and address, frozen lines and the fee.
3. The customer refreshes the cart from that same menu. `Cart.check_basket` compares the subtotal alone with the minimum. A refusal discards the in-memory order.
4. `OrderRepository.insert_and_clear_cart` allocates the order number, writes the `PLACED` order and its lines and clears the stored cart in one transaction. `Controllers.edit_shopping` serializes changes per customer and commits after the route builds the receipt.

## Owner and Delivery operations

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| GET | `/restaurants/{id}/orders` | Owner header and optional query `status`, e.g. `PLACED` | 200 `OrderView[]`, possibly `[]` | 400 invalid status or header, 404 scope mismatch or unknown assignment, 503 Delivery only for orders that reached acceptance |
| POST | `/orders/{id}/accept` | Owner header and `AcceptIn` `{prepMinutes}` | 200 `Acceptance` · `ACCEPTED` | 400 invalid header, ID, district or minutes (integer 5–90), 404 missing or out-of-scope order, 409 no longer `PLACED` at validation or save, 503 Delivery |
| POST | `/orders/{id}/reject` | Owner header and `RejectIn` `{reason}` | 200 `Status` · `REJECTED` | 400 invalid header, ID or blank reason, 404 missing or out-of-scope order, 409 not `PLACED` |
| POST | `/orders/{id}/ready` | Owner header | 200 `Status` · `READY` | 400 invalid header or ID, 404 missing or out-of-scope order, 409 not `ACCEPTED` |
| GET | `/orders/{id}/job` | Delivery only | 200 `Job` from the stored order | 400 invalid ID, 404 order |
| POST | `/orders/{id}/picked-up` | Delivery only | 200 `Status` · `PICKED_UP` | 400 invalid ID, 404 order, 409 not `READY` |
| POST | `/orders/{id}/delivered` | Delivery only | 200 `Completion` · `DELIVERED` | 400 invalid ID, 404 order, 409 not `PICKED_UP` |

**Order status (F-23–F-25, BR-13–BR-14).** Store the non-blank reason on rejection. Only `PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED`, `PLACED → REJECTED` and `PLACED → CANCELLED` are legal. The last state on each path is final. Without a filter the owner sees open orders (`PLACED`, `ACCEPTED`, `READY`, `PICKED_UP`). Delivery checks the assigned courier and active job before calling Ordering. All three calls from Delivery use local order data to avoid a circular HTTP call.

## JSON fields

IDs for restaurants, items and couriers are strings. Send quantities, preparation minutes and the cancellation `customerId` as JSON integers. The same numeric bounds as path IDs apply to `customerId`. `open` and `available` are booleans. Times are ISO 8601 local date-times. Amounts are decimal strings in TL with two fractional digits, such as `"29.00"`. A question mark denotes a nullable value. Lists use `[]`. Each shape maps to its `Out` model in the DCD, for example `ReceiptOut` for `Receipt`.

| Shape | Fields |
| --- | --- |
| `Address` | `district, street` |
| `Customer` | `customerId, name, email, address: Address` |
| `RestaurantRef` | `restaurantId, name, district` |
| `Restaurant` | `RestaurantRef` fields plus `cuisine, open, minimumBasket, deliveryFee` |
| `Item` | `itemId, name, price, available` |
| `Menu` | `restaurant: Restaurant` and `categories`, an object mapping each category name to `Item[]` |
| `Line` | `itemId, itemName, unitPrice, quantity, lineTotal` |
| `CartLine` | `Line` fields plus `available` |
| `Cart` | `restaurantId?, lines: CartLine[], subtotal, deliveryFee, total` |
| `Status` | `orderId, status` |
| `Receipt` | `Status` fields plus `restaurant: RestaurantRef, deliveryAddress: Address, lines: Line[], subtotal, deliveryFee, total, placedAt, paymentMethod`. Payment is always `"CASH_ON_DELIVERY"`. |
| `OrderView` | `Receipt` fields plus `prepMinutes?, acceptedAt?, reason?, courierId?` |
| `Acceptance` | `Status` fields plus `prepMinutes, acceptedAt, courierId?` |
| `Job` | `Status` fields plus `restaurant: RestaurantRef, deliveryAddress: Address` |
| `Completion` | `Status` fields plus `deliveryDistrict` |
| `Error` | `detail` |

Each line total is unit price × quantity. Subtotal is the sum of line totals. Total is subtotal + delivery fee. Ordering calculates the fee as `15.00 + 7.00 × ceil(km)` using its own symmetric district distances, including `sameDistrictKm`. For R01 to Kadıköy, 2 km costs 29.00 TL. A basket of 150.00 TL meets R01's minimum and totals 179.00 TL. A basket of 140.00 TL fails even though adding the fee would put it above the minimum.

## Calls made by Ordering

The domain owns the [gateway Protocols](../diagrams/dcd-ordering.puml). `main.py` injects a clock starting at `FOODFLOW_TIME` or system time. The HTTP clients in `dal/clients.py` use synchronous `httpx` with a 2-second timeout on every call. `CATALOG_URL` and `DELIVERY_URL` replace the default `http://localhost:8001` and `http://localhost:8003`. These are the contracts Ordering needs from Catalog (8001) and Delivery (8003).

| Gateway method | HTTP request | Result used by Ordering |
| --- | --- | --- |
| `CatalogGateway.restaurants` | GET `/restaurants?cuisine=…&district=…` | Matching restaurant IDs, names, districts, cuisines, opening status and minimum baskets |
| `CatalogGateway.menu` | GET `/restaurants/{id}/menu` | Restaurant details including district and minimum basket, grouped items with IDs, names, prices and availability |
| `CatalogGateway.is_open` | GET `/restaurants/{id}/open?at=…` | Catalog's opening decision at the injected clock time, checked on add and placement |
| `DeliveryGateway.assign` | POST `/assignments` with `{orderId, restaurantDistrict}` | `{orderId, courierId}`. The client reads `courierId`, which is null while queued |
| `DeliveryGateway.courier_for` | GET `/assignments/{orderId}` | `{orderId, courierId}` from Delivery's assignment history, including jobs completed or assigned after a wait |

**Accept order.** `OrderActions.accept` checks the owner's restaurant. `Order.accept` checks `PLACED` and the 5–90 minute range before calling `DeliveryGateway.assign` with the stored restaurant district. After an assignment or queue entry, `OrderActions` calls `OrderRepository.save(order, expected_status=OrderStatus.PLACED)`. Only a successful save of `ACCEPTED`, `acceptedAt` and `prepMinutes` returns 200 with the courier ID or null.

**Concurrent status changes (BR-14).** For every transition, `OrderActions._transition` captures the original status and edits a copy. `Controllers.edit_orders` defers the SQLite write lock until the first write and commits only on successful exit. `SqliteOrderRepository.save` checks that status in the same update that writes the new state (`WHERE order_id = ? AND status = ?`). If no row matches, it rolls back and raises `OrderStatusConflict`. The API returns 409 and discards the stale result.

For example, if a customer cancels while acceptance waits for Delivery, the stored status is now `CANCELLED`. The late acceptance matches no `PLACED` row. It cannot overwrite the cancellation or save preparation details. The owner receives `{"detail":"Order status changed. Refresh the order."}`.

**Refusals from Catalog and Delivery.** Both clients propagate a 400 as `ValueError` with the upstream detail. A 404 from Catalog, or from Delivery when `courier_for` asks about an unknown order, raises `NotFound` and the API returns 404. A closed restaurant, an unavailable item or a subtotal below the minimum raises `Conflict` and the API returns 409.

**Unavailable service.** A timeout, a connection failure or an unusable reply (such as a 500) raises `GatewayUnavailable`. The API returns 503 without saving local changes. For example, when Delivery is down during acceptance, return `{"detail":"Delivery is unavailable. Refresh the order and retry if it is still PLACED."}`. `HttpDeliveryClient.assign` repeats an unavailable call once after 0.25 seconds before it raises the error. A retry uses the same order number so Delivery can return an existing job or queue entry if its reply was lost. A Catalog outage during checkout leaves the cart intact and creates no order.

**Order lists (F-15, F-31).** Filter locally first. Sort both customer and restaurant lists by order number, lowest first. Only orders with an acceptance time need a courier lookup. A null courier then means waiting. For `PLACED`, `REJECTED` and `CANCELLED`, return null without calling Delivery. The owner's `PLACED` list therefore works during a Delivery outage.

**Persistence (BR-18).** Ordering uses parameterised `sqlite3` queries. The customer repository loads and saves each customer with their cart. On first start, Ordering seeds distances from its private copy of `districts.json`. On restart it restores its own SQLite data and continues order numbering. Damaged state stops startup with a clear error.

**OpenAPI.** The API implementation in [#190](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/issues/190) provides `/openapi.json`. See the [checked-in schema](ordering.openapi.json).
