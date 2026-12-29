# Delivery API · Iteration 3 (D3)

**FastAPI · port 8003** · [Service boundaries](../service-decomposition.md) · [Python DCD](../diagrams/dcd-delivery.puml) · [Design audit](../diagrams/design-audit.md) · [Requirements](../supplementary-spec.md#f-functionality)

**Change log (I2 → I3).** HTTP requests replace console calls to the courier objects. Delivery owns courier state (online, current district, job), jobs, the waiting queue and its own copy of the district distances used for BR-15. It asks Ordering to change an order's status and to describe the order, and Ordering asks it for assignments, so neither service needs access to another database. F-26–F-30, BR-15 and BR-16 live here. Review round: Delivery settles a replayed pick-up or delivery and removes stale jobs by itself, using only endpoints that already exist in Ordering. The current job shows `orderStatus` and answers 503 when Ordering is down. A replay of pick-up or delivery gets the same 200 again, whether Delivery or Ordering holds the record of the first call. The stale-job cleanup replaces a withdrawal call, because Ordering's API is the fixed contract and has none.

## How to read the tables

- Send UTF-8 JSON. Each `In` type is a Pydantic request body. Braces list the required JSON fields. A dash means no body. Names in the success column refer to the [JSON fields](#json-fields) below.
- In a courier path, `{id}` is a courier ID of the form `C` followed by exactly two digits, such as `C01`. In an order path, `{orderId}` is the positive integer order number that Ordering issued, at most 2⁶³ − 1. Send `orderId` in an assignment body as a JSON integer. Couriers identify themselves with ID and PIN at login only. Later requests name the courier in the path.
- A refusal returns `{"detail":"…"}` with one actionable message. **400** covers malformed input on every route (including FastAPI validation errors) and a wrong PIN, **404** a missing resource, **409** a conflict with current state or business rule, and **503** an unavailable Ordering service. The tables identify specific failures. Refusals leave local state unchanged, with one exception described under [Jobs](#jobs).
- Route functions parse the request, call the domain and map the result. Middleware logs requests and refusals in `logs/delivery.log` using the route, outcome and reason. Omit PINs and request bodies.

## Couriers

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/couriers/login` | `LoginIn` `{courierId, pin}` | 200 `Courier` | 400 invalid ID or wrong PIN, 404 unknown courier |
| POST | `/couriers/{id}/online` | — | 200 `Courier`; `currentOrderId` shows a waiting order handed over at once | 400 invalid ID, 404 courier, 409 already online |
| POST | `/couriers/{id}/offline` | — | 200 `Courier` | 400 invalid ID, 404 courier, 409 already offline or holding a job |
| GET | `/couriers/{id}/job` | — | 200 `CurrentJob`; `job` is null when the courier has none, and Ordering is not called then | 400 invalid ID, 404 courier, 409 Ordering refused the lookup, 503 Ordering (only when the courier has a job) |

Couriers come from `couriers.json` on first start: name, start district and PIN, all offline. A courier keeps its current district between sessions. Going online hands over the oldest waiting order, if there is one (BR-15). A courier with a job cannot go offline (BR-16). `GET /couriers/{id}/job` returns the active job together with the order's current status, the restaurant and the delivery address, all asked from Ordering. A courier without a job gets 200 with `job` null and Ordering is not called. If Ordering does not answer, the request fails with 503 (`GatewayUnavailable`), so `order` is never null. If Ordering refuses the lookup (for example it does not know the order), the request fails with 409 and Ordering's message; that signals inconsistent data and is not a normal case. The job `status` stays `ASSIGNED` while the order moves from `ACCEPTED` to `READY`, so the courier reads `orderStatus` to see when pick-up is possible.

## Jobs

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/couriers/{id}/pickup/{orderId}` | — | 200 `Job` · `PICKED_UP` (also for a replay) | 400 invalid ID, 404 courier or order, 409 assigned to another courier, still waiting, already `DELIVERED`, concurrent change or Ordering refused (for example not `READY`, or the order was cancelled and its job removed), 503 Ordering |
| POST | `/couriers/{id}/deliver/{orderId}` | — | 200 `Job` · `DELIVERED` (also for a replay) | 400 invalid ID, 404 courier or order, 409 assigned to another courier, still waiting, still `ASSIGNED`, concurrent change or Ordering refused, 503 Ordering |

**Pick up and deliver (BR-14, BR-15, BR-16).**

1. `DeliveryDesk` checks its own rules first: the courier exists, the order has a job, the job belongs to this courier, and the job is in the right state. If the job already holds the target state (`PICKED_UP` on pick-up, `DELIVERED` on delivery), the request is a replay: Delivery answers 200 with the stored job, does not call Ordering and changes nothing. The `Job` is the whole response, so no earlier answer needs storing. The refusal names the assigned courier, for example `Order #1002 is assigned to C01.`
2. After the read transaction closes, the desk applies `Job.pick_up` or `Job.deliver` to a copy using the local clock. Only then does it ask Ordering to change the order. Ordering requires `READY` for pick-up and `PICKED_UP` for delivery.
3. In a new transaction, the desk saves the copy against the original job status. Pick-up changes only the job. On delivery the desk reloads the courier, calls `Courier.finish_job` with the returned district, offers the first waiting order and saves the courier before committing.

Delivery does not keep the delivery address. It needs only the district from Ordering's answer.

**Stale jobs.** Ordering's gateway has no way to tell Delivery that an acceptance was lost. A cancellation or rejection that wins the race against an acceptance can therefore leave a job or queue entry for an order that was never accepted. Delivery cleans it up itself. When Ordering refuses a pick-up with 409, Delivery reads the order with `job_details`. If `orderStatus` is `CANCELLED` or `REJECTED`, it removes the job and frees the courier, who may then receive the oldest waiting order. It answers 409 `Order #1002 was cancelled. Its job was removed.` This is the only refusal that changes Delivery's data. Delivery removes a job for no other status. An order that is `ACCEPTED` or later keeps its assignment, so a duplicate acceptance that lost a race can never cause a removal. Until the courier tries to pick up, `GET /couriers/{id}/job` shows the stale job with its `orderStatus`.

**Queue entries and the cost of staleness.** A queue entry for such an order is not checked while it waits, because going online must work while Ordering is down. It becomes a job when a courier goes online or delivers, and the rule above removes it at the first pick-up attempt. This cleanup is pulled by the courier. Ordering offers no withdrawal call, and the pull also works when Delivery was down at the moment of the cancellation. Until the courier tries, that courier holds a job that cannot be completed, cannot go offline (BR-16) and is skipped for new assignments. The courier sees `orderStatus` `CANCELLED` or `REJECTED` on `GET /couriers/{id}/job` and clears the job by attempting the pick-up.

## Assignments (Ordering only)

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/assignments` | `AssignmentIn` `{orderId, restaurantDistrict}` | 200 `Assignment`; null `courierId` means the order waits | 400 invalid ID or unknown district |
| GET | `/assignments/{orderId}` | — | 200 `Assignment` from the assignment history | 400 invalid ID, 404 unknown order |

**Assign (F-26–F-30, BR-15, BR-16).** `Dispatcher.choose_courier` takes the online couriers without a job. It picks the one whose current district is nearest to the restaurant's district, using the distance table (`sameDistrictKm` inside one district). Ties go to the lowest courier ID. Delivery validates the district against its own `DistrictMap` before looking up a previous assignment. Ordering propagates a 400 for an unknown district. If nobody qualifies, the order joins the waiting queue and the answer has a null courier. Repeating the call for the same order returns the stored result, so Ordering can retry after a lost reply.

**Late assignment.** When a courier goes online, delivers or releases a stale job, `Dispatcher.choose_waiting` gives them the first entry by queue insertion position. The stored `queued_at` time can go backwards when a service restarts with `FOODFLOW_TIME`. Ordering is not told. It asks `GET /assignments/{orderId}` when it lists an order that reached acceptance. A waiting order answers with a null courier. Orders already picked up or delivered keep their courier in the history.


## JSON fields

IDs for orders are integers and IDs for couriers are strings. `online` is a boolean. Times are ISO 8601 local date-times. A question mark denotes a nullable value. `RestaurantRef` and `Address` are the shapes of [Ordering's API](ordering.md#json-fields). Each shape maps to its `Out` model in the DCD, for example `CourierOut` for `Courier`.

| Shape | Fields |
| --- | --- |
| `Courier` | `courierId, name, online, district, currentOrderId?` |
| `Job` | `orderId, courierId, restaurantDistrict, status, assignedAt, pickedUpAt?, deliveredAt?` |
| `OrderInfo` | `restaurant: RestaurantRef, deliveryAddress: Address, orderStatus` |
| `JobView` | `Job` fields plus `order: OrderInfo` |
| `CurrentJob` | `job: JobView?` |
| `Assignment` | `orderId, courierId?` |
| `Error` | `detail` |

`status` of a job is `ASSIGNED`, `PICKED_UP` or `DELIVERED`. `orderStatus` is Ordering's order status (`PLACED`, `ACCEPTED`, `READY`, `PICKED_UP`, `DELIVERED`, `REJECTED` or `CANCELLED`), copied from the `status` of Ordering's `Job`. It is separate from the job `status` and is never stored in Delivery. `district` of a courier is its current district. The PIN is never returned.

## Calls made by Delivery

The domain owns the [gateway Protocols](../diagrams/dcd-delivery.puml). `main.py` injects a clock starting at `FOODFLOW_TIME` or system time. The HTTP client `HttpOrderingClient` in `dal/clients.py` uses synchronous `httpx` with a 2-second timeout on every call. `ORDERING_URL` replaces the default `http://localhost:8002`. These are the calls Delivery makes to Ordering (8002). All of them exist in Ordering's API as written, and Ordering answers all three from its stored orders without calling Delivery back, so no call chain forms.

| Gateway method | HTTP request | Result used by Delivery |
| --- | --- | --- |
| `OrderingGateway.mark_picked_up` | POST `/orders/{orderId}/picked-up` | `Status`; Delivery needs only the 200. A 409 is settled with `job_details` |
| `OrderingGateway.mark_delivered` | POST `/orders/{orderId}/delivered` | `Completion`; the `deliveryDistrict` becomes the courier's district. After a 409 it comes from `job_details` |
| `OrderingGateway.job_details` | GET `/orders/{orderId}/job` | Ordering's `Job` (not Delivery's); its `status` becomes `orderStatus`, with the restaurant and delivery address it completes `OrderInfo`. Also used to settle a 409 |

**Unavailable service.** A timeout, a connection failure or an unusable reply (such as a 500) raises `GatewayUnavailable`. The API returns 503 without saving local changes, for example `{"detail":"Ordering is unavailable. Try again in a moment."}`. A 404 or 409 from Ordering raises `GatewayRefused`, which carries the status. The API returns 409 with Ordering's message and saves nothing, with two exceptions: the stale-job removal (see Jobs) and a settled replay (see Repeated transitions below), where Delivery saves. Delivery's own routes (`login`, `online`, `offline` and `/assignments`) never call Ordering, so they work while it is down. `GET /couriers/{id}/job` calls Ordering only for a courier with a job and answers 503 when Ordering is down.

**Concurrent changes (BR-16).** Every local unit of work starts with `BEGIN IMMEDIATE`, so assignment and a courier going online cannot choose the same courier at once. Pick-up and delivery call Ordering between two units of work. `DeliveryDesk` captures the job's original status first. `SqliteJobRepository.save` checks it in the same update that writes the new state (`WHERE order_id = ? AND status = ?`). If no row matches, the repository rolls back and raises `JobStatusConflict`. The API returns 409 and discards the stale result.

**Repeated transitions.** There are two replay cases, and both answer 200.
1. *Delivery saved the first call.* The job already holds the target state, so Delivery answers from its own record without calling Ordering (see step 1 under Jobs).
2. *Ordering committed but Delivery's save failed.* The job is still `ASSIGNED` or `PICKED_UP`, and the courier repeats the request. Ordering answers a replay of `picked-up` or `delivered` with 409 (not `READY`, not `PICKED_UP`). Delivery then reads the order with `job_details`. If `orderStatus` already has the target value (`PICKED_UP` after a pick-up, `DELIVERED` after a delivery), the earlier call had succeeded, so Delivery runs its normal save and answers 200. For a delivery the district is `deliveryAddress.district` from `job_details`, which Delivery treats as the delivery district that Ordering's `Completion` reports as `deliveryDistrict`.

For any other status the original 409 stands, or the stale-job rule under Jobs applies. A 404, or no answer from Ordering, is never settled this way.

**Persistence (BR-18).** Delivery uses parameterised `sqlite3` queries. On first start it loads `couriers.json` and its private copy of `districts.json`. On restart it restores couriers (online state, district, job), jobs and the waiting queue. Damaged state stops startup with a clear error.

**OpenAPI.** The API implementation in [#189](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/issues/189) provides `/openapi.json`. See the [checked-in schema](delivery.openapi.json).