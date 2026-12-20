# Delivery API · Iteration 3 (D3)

**FastAPI · port 8003** · [Service boundaries](../service-decomposition.md) · [Python DCD](../diagrams/dcd-delivery.puml) · [Requirements](../supplementary-spec.md#f-functionality)

**Change log (I2 → I3).** HTTP requests replace console calls to the courier objects. Delivery owns courier state (online, current district, job), jobs, the waiting queue and its own copy of the district distances used for BR-15. It asks Ordering to change an order's status and to describe the order, and Ordering asks it for assignments, so neither service needs access to another database. F-26–F-30, BR-15 and BR-16 live here.

## How to read the tables

- Send UTF-8 JSON. Each `In` type is a Pydantic request body. Braces list the required JSON fields. A dash means no body. Names in the success column refer to the [JSON fields](#json-fields) below.
- In a courier path, `{id}` is the courier ID such as `C01`. In an order path, `{orderId}` is the positive integer order number that Ordering issued. Couriers identify themselves with ID and PIN at login only. Later requests name the courier in the path.
- A refusal returns `{"detail":"…"}` with one actionable message. **400** covers malformed input on every route (including FastAPI validation errors) and a wrong PIN, **404** a missing resource, **409** a conflict with current state or business rule, and **503** an unavailable Ordering service. The tables identify specific failures. Refusals leave local state unchanged.
- Each router parses the request, calls one domain method and maps the result. Log every request and refusal in `logs/delivery.log` using the route, outcome and reason. Omit PINs and request bodies.

## Couriers

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/couriers/login` | `LoginIn` `{courierId, pin}` | 200 `Courier` | 400 invalid ID or wrong PIN, 404 unknown courier |
| POST | `/couriers/{id}/online` | — | 200 `Courier`; `currentOrderId` shows a waiting order handed over at once | 400 invalid ID, 404 courier, 409 already online |
| POST | `/couriers/{id}/offline` | — | 200 `Courier` | 400 invalid ID, 404 courier, 409 already offline or holding a job |
| GET | `/couriers/{id}/job` | — | 200 `CurrentJob`, with `job` null when the courier has none | 400 invalid ID, 404 courier |

Couriers come from `couriers.json` on first start: name, start district and PIN, all offline. A courier keeps its current district between sessions. Going online hands over the oldest waiting order, if there is one (BR-15). A courier with a job cannot go offline (BR-16). `GET /couriers/{id}/job` returns the stored job and asks Ordering for the restaurant and the delivery address. While Ordering is down, `order` is null and the request still succeeds.

## Jobs

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/couriers/{id}/pickup/{orderId}` | — | 200 `Job` · `PICKED_UP` | 400 invalid ID, 404 courier or order, 409 assigned to another courier, still waiting, not `ASSIGNED`, or Ordering refused (for example not `READY`), 503 Ordering |
| POST | `/couriers/{id}/deliver/{orderId}` | — | 200 `Job` · `DELIVERED` | 400 invalid ID, 404 courier or order, 409 assigned to another courier, not `PICKED_UP`, or Ordering refused, 503 Ordering |

**Pick up and deliver (BR-14, BR-15, BR-16).**

1. `DeliveryDesk` checks its own rules first: the courier exists, the order has a job, the job belongs to this courier, and the job is in the right state. The refusal names the assigned courier, for example `Order #1002 is assigned to C01.`
2. It calls Ordering to change the order's status. Ordering alone decides whether the order is `READY` (pick-up) or `PICKED_UP` (delivery).
3. It saves the job and courier in one SQLite transaction. After a delivery, `Courier.finish_job` frees the courier and sets its district to the `deliveryDistrict` that Ordering returned. The oldest waiting order, if any, becomes the courier's new job in the same transaction.

Delivery does not keep the delivery address. It needs only the district from Ordering's answer.

## Assignments (Ordering only)

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/assignments` | `AssignmentIn` `{orderId, restaurantDistrict}` | 200 `Assignment`; null `courierId` means the order waits | 400 invalid ID or unknown district |
| GET | `/assignments/{orderId}` | — | 200 `Assignment` from the assignment history | 400 invalid ID, 404 unknown order |
| DELETE | `/assignments/{orderId}` | — | 204 removes an unstarted assignment | 400 invalid ID, 404 unknown order, 409 already picked up or delivered |

**Assign (F-26–F-30, BR-15, BR-16).** `Dispatcher.choose_courier` takes the online couriers without a job. It picks the one whose current district is nearest to the restaurant's district, using the distance table (`sameDistrictKm` inside one district). Ties go to the lowest courier ID. If nobody qualifies, the order joins the waiting queue and the answer has a null courier. Repeating the call for the same order returns the stored result, so Ordering can retry after a lost reply.

**Late assignment.** When a courier goes online or delivers, `Dispatcher.choose_waiting` gives them the waiting order that was accepted first. Ordering is not told. It asks `GET /assignments/{orderId}` when it lists an order that reached acceptance. A waiting order answers with a null courier. Orders already picked up or delivered keep their courier in the history.

**Withdraw.** Ordering calls `DELETE /assignments/{orderId}` when it cannot save an acceptance that Delivery has already assigned, for example after a cancellation that arrived first. Delivery removes the waiting entry, or the `ASSIGNED` job and frees the courier, who may then receive the oldest waiting order.

## JSON fields

IDs for orders are integers and IDs for couriers are strings. `online` is a boolean. Times are ISO 8601 local date-times. A question mark denotes a nullable value. `RestaurantRef` and `Address` are the shapes of [Ordering's API](ordering.md#json-fields). Each shape maps to its `Out` model in the DCD, for example `CourierOut` for `Courier`.

| Shape | Fields |
| --- | --- |
| `Courier` | `courierId, name, online, district, currentOrderId?` |
| `Job` | `orderId, courierId, restaurantDistrict, status, assignedAt, pickedUpAt?, deliveredAt?` |
| `OrderInfo` | `restaurant: RestaurantRef, deliveryAddress: Address` |
| `JobView` | `Job` fields plus `order: OrderInfo?` |
| `CurrentJob` | `job: JobView?` |
| `Assignment` | `orderId, courierId?` |
| `Error` | `detail` |

`status` of a job is `ASSIGNED`, `PICKED_UP` or `DELIVERED`. `district` of a courier is its current district. The PIN is never returned.

## Calls made by Delivery

The domain owns the [gateway Protocols](../diagrams/dcd-delivery.puml). `main.py` injects a clock starting at `FOODFLOW_TIME` or system time. The HTTP client `HttpOrderingClient` in `dal/clients.py` uses synchronous `httpx` with a 2-second timeout on every call. These are the contracts Delivery needs from Ordering (8002).

| Gateway method | HTTP request | Result used by Delivery |
| --- | --- | --- |
| `OrderingGateway.mark_picked_up` | POST `/orders/{orderId}/picked-up` | `Status`; Delivery needs only the 200 |
| `OrderingGateway.mark_delivered` | POST `/orders/{orderId}/delivered` | `Completion`; the `deliveryDistrict` becomes the courier's district |
| `OrderingGateway.job_details` | GET `/orders/{orderId}/job` | Ordering's `Job` (not Delivery's); restaurant and delivery address become `OrderInfo` |

**Unavailable service.** A timeout or connection failure raises `GatewayUnavailable`. The API returns 503 without saving local changes, for example `{"detail":"Ordering is unavailable. Try again in a moment."}`. A 404 or 409 from Ordering raises `GatewayRefused`. The API returns 409 with Ordering's message and saves nothing. `login`, `online`, `offline` and the assignment routes never call Ordering, so they work while it is down.

**Concurrent changes (BR-16).** Every local unit of work starts with `BEGIN IMMEDIATE`, so assignment and a courier going online cannot choose the same courier at once. Pick-up and delivery call Ordering between two units of work. `DeliveryDesk` captures the job's original status first. `SqliteJobRepository.save` checks it in the same update that writes the new state (`WHERE order_id = ? AND status = ?`). If no row matches, it rolls back and raises `JobStatusConflict`. The API returns 409 and discards the stale result.

**Repeated transitions.** If Delivery's own save fails after Ordering changed the order, the courier repeats the request. Delivery relies on Ordering answering 200 when an order is already in the requested status, as it does for `POST /assignments`.

**Persistence (BR-18).** Delivery uses parameterised `sqlite3` queries. On first start it loads `couriers.json` and its private copy of `districts.json`. On restart it restores couriers (online state, district, job), jobs and the waiting queue. Damaged state stops startup with a clear error.

**OpenAPI.** The API implementation exports FastAPI's `/openapi.json` as `docs/api/delivery.openapi.json`.