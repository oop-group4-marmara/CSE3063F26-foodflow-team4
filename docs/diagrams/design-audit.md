# Iteration 3 design audit · #199

The three FastAPI applications at `98ec005` expose 33 operations. Their generated OpenAPI schemas match the checked-in exports. The class diagrams group module-level endpoint functions under their `APIRouter` instances. Python names use snake_case and HTTP bodies use camelCase.

## Changes during implementation

| Flow | Design decision and effect | Diagrams and API |
| --- | --- | --- |
| Catalog menu edits | The console sends the restaurant ID after login. Public menu reads ignore it. For writes, `Catalog._for_owner` checks the header against the path and edits a copy. The repository writes the restaurant and its menu in one transaction. Startup reads the seed only if the restaurant table is empty. | [Catalog classes](dcd-catalog.puml) · [Menu](dsd-manage-menu.puml) · [Persistence](dsd-persistence.puml) · [6 operations](../api/catalog.md) |
| Cart and checkout | `Controllers.edit_shopping` serializes edits per customer while deferring the SQLite write lock. `Order.from_cart` snapshots available items before the customer checks the refreshed subtotal. A failed minimum check discards the draft. The insert and cart clear commit together. | [Ordering classes](dcd-ordering.puml) · [Add item](dsd-add-item.puml) · [Place order](dsd-place-order.puml) · [19 operations](../api/ordering.md) |
| Acceptance and competing changes | `HttpDeliveryClient.assign` retries once after 0.25 s on `GatewayUnavailable`. Delivery reuses an existing job or queue entry by order ID. `OrderActions._transition` saves a copy only if the stored status still matches, so a late reply cannot overwrite a cancellation or rejection. | [Accept](dsd-accept-order.puml) · [Delivery outage](dsd-accept-order-delivery-down.puml) · [Cancel or reject](dsd-cancel-reject-order.puml) |
| Dispatch and handover | Delivery checks a job copy before calling Ordering outside the transaction. A second unit of work saves against the original status. A 409 prompts a lookup for a completed transition or a stale pick-up. When a courier becomes free, the first waiting entry by insertion position wins, even if the clock restarted. | [Delivery classes](dcd-delivery.puml) · [Availability](dsd-courier-online.puml) · [Pick-up and delivery](dsd-pickup-deliver.puml) · [8 operations](../api/delivery.md) |

## GRASP and SOLID in the code

| Label in the implementation | Responsibility |
| --- | --- |
| GRASP Controller | [Delivery routes](../../services/delivery/foodflow_delivery/api/routes.py) delegate each request to [DeliveryDesk](../../services/delivery/foodflow_delivery/domain/delivery_desk.py). |
| GRASP Creator | [DeliveryDesk._create_job](../../services/delivery/foodflow_delivery/domain/delivery_desk.py) has the courier, order ID, district and clock needed to build a job. |
| GRASP Information Expert | [Courier](../../services/delivery/foodflow_delivery/domain/courier.py) knows whether it is free (BR-16). [Job](../../services/delivery/foodflow_delivery/domain/job.py) guards its transitions. |
| GRASP Pure Fabrication | [Dispatcher](../../services/delivery/foodflow_delivery/domain/dispatcher.py) combines availability and distances (BR-15). [ErrorMapper](../../services/delivery/foodflow_delivery/api/errors.py) translates domain errors into HTTP responses. |
| SOLID DIP, ISP | The domain defines [small repository Protocols](../../services/delivery/foodflow_delivery/domain/repositories.py). The SQLite unit of work supplies the three repositories needed for dispatch. District loading happens separately at startup. |
