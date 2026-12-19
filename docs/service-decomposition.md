# FoodFlow service decomposition (Iteration 3, D2)

[UML component diagram](diagrams/component-services.puml) · [Iteration 3 plan](iteration-plan.md#iteration-3)

**Change log (I2 → I3).** Three FastAPI services replace the Java application and its shared database so that each can start and recover independently. The console client preserves the customer, owner and courier commands.

## Ownership

The table assigns each business rule to one service. F-1 to F-32 refer to the [supplementary specification](supplementary-spec.md#f-functionality). The brief groups these requirements into features F1 to F18. For example, F8 covers menu management and F-8 covers the single-restaurant cart.

| Component | Data it owns | Rules and functional requirements | Services it calls |
| --- | --- | --- | --- |
| **Catalog** (8001) | Restaurants, their districts, opening hours, minimum baskets, owner PINs and menus with current prices and availability | BR-10 opening hours, BR-17 live menu prices and availability.<br>F-16, F-17, F-19, F-20 | None |
| **Ordering** (8002) | Customers, addresses, carts, numbered orders, restaurant and order line snapshots, fees, preparation times, rejection reasons, order status and district distances for pricing | BR-1 quantity, BR-2 single restaurant, BR-3 merge lines, BR-4 checkout prerequisites, BR-5 totals.<br>BR-6 numbering, BR-7 snapshots, BR-8 customer identity, BR-9 invalid input.<br>BR-11 minimum basket, BR-12 fee, BR-13 accept/reject/cancel, BR-14 transitions, BR-18 persistence.<br>F-1–F-15, F-18, F-21–F-25 | Catalog via `CatalogGateway`, Delivery via `DeliveryGateway` |
| **Delivery** (8003) | Couriers, PINs, online state, current districts, active jobs, assignment history by order number, waiting queue and district distances for dispatch | BR-15 dispatch and reassignment, BR-16 one active job and assigned-courier checks.<br>F-26–F-30 | Ordering via `OrderingGateway` |
| **Console client** | None | None. Reads commands, prints results and shows one clear message on refusal. | Catalog, Ordering and Delivery |

### Features that cross boundaries

- **Browse and view menus (F2–F4).** Catalog filters restaurants and groups menu items. Ordering adds the customer's delivery fee to the results (F-3–F-5).
- **Order status (F16, F-31).** Ordering can list `PLACED` orders while Delivery is down. Only orders that reached `ACCEPTED` need a courier lookup. Delivery keeps the assignment by order number even after the job ends, so order history includes couriers assigned after a wait.
- **Current job (F16, F-31).** Delivery checks the courier's active job before asking Ordering for its status, restaurant and delivery address. Ordering reads these details locally. This avoids a call back to Delivery.
- **Persistence (F17).** Ordering owns BR-18 for order history and increasing order numbers. Each service saves and restores its own SQLite file. On first start, Catalog seeds from `restaurants.json` and Delivery from `couriers.json`. Ordering and Delivery each use a private copy of `districts.json`. Damaged state stops the affected service with a clear error.
- **Logging (F18, F-32).** Each API logs requests and refusals to `logs/<service>.log`. Ordering owns BR-9 for customer input. All services reject invalid requests without changing state.

## Why these boundaries

**Catalog** knows whether a restaurant is open and an item is available. Keeping opening hours, menu edits and owner login together gives one answer to both browsing and checkout (GRASP Information Expert). Catalog owns the live price under BR-17. Ordering handles the snapshot required by that rule through BR-7. At placement, it copies the current item name, unit price and quantity into each order line. Later menu edits leave the receipt unchanged.

**Ordering** keeps the cart, address and order together so one local transaction can create the order and clear the cart (High Cohesion). It checks the subtotal against Catalog's minimum basket and fixes the fee from the restaurant district to the delivery district. R01 to Kadıköy costs 29.00 TL even when no courier is online. Saving the restaurant ID, name and district with the order lets the owner accept it without a second Catalog lookup.

**Delivery** measures a different distance, from courier to restaurant. It selects a courier, reserves the job and manages the queue in one place. Ordering alone changes order status. Dispatch needs only the order number and restaurant district, so it stays independent of customer records and pricing (Low Coupling). No service reads another service's files or joins its tables.

## HTTP calls

1. **Add item and place order (Ordering → Catalog).** On add and again at checkout, Ordering checks with Catalog that the restaurant is open and each item exists and is available. It uses current prices. A refusal leaves the cart intact.
2. **Accept order (Ordering → Delivery).** Ordering checks that the order belongs to the owner's restaurant, is `PLACED` and has a requested preparation time of 5–90 minutes. It calls `POST /assignments` with `orderId` and `restaurantDistrict`. Delivery selects the nearest free online courier, breaking ties by lowest ID. If none is free, it queues the order and returns `courierId: null`. Either successful response lets Ordering save `ACCEPTED`.
3. **Pick up and deliver (Delivery → Ordering).** Delivery checks that the courier holds the job. It calls `POST /orders/{id}/picked-up` or `POST /orders/{id}/delivered`. Ordering enforces `READY → PICKED_UP → DELIVERED`. When Ordering confirms delivery, it returns the destination district. Delivery moves the courier there and releases the job. A courier who finishes a job or goes online takes the oldest waiting order, if any.

Every synchronous REST call has an `httpx` timeout. The calling service waits for success before saving local changes. A timeout or connection failure raises `GatewayUnavailable` and the API returns `503`. If Delivery is down during acceptance, the order stays `PLACED` and the client tells the owner to retry. The same order number identifies the assignment if a reply is lost, so a retry must reuse the existing job or queue entry.

## Python layout

```text
services/catalog/foodflow_catalog/{api,domain,dal}/
services/ordering/foodflow_ordering/{api,domain,dal}/
services/delivery/foodflow_delivery/{api,domain,dal}/
client/foodflow_client/
```

Each Python 3.12+ service wires its three tiers in `main.py` (`api → domain ← dal`). FastAPI routers parse Pydantic requests, call a domain method and map its result to a response. The plain Python domain owns the rules and the repository and gateway `Protocol` interfaces. The DAL implements repositories with parameterised `sqlite3` queries. HTTP clients implement the gateway interfaces outside the domain so tests can replace them with fakes (Dependency Inversion).
