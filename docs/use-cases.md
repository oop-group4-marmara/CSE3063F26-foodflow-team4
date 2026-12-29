# Use-case model · Iteration 3

**Change log (I2 → I3).**
- **Service system.** FoodFlow is now three services (Catalog, Ordering, Delivery) and a console client. Actors, use-case goals and step numbers are unchanged, so SSDs and contracts still point to the same steps. FoodFlow stays one system in this model; the services appear only where their failure changes what an actor sees.
- **New shared extension S2, a called service does not answer.** Why: a use case can now fail part-way because another service is stopped or slow (R-9 to R-11, P-4). Added to UC2–UC8, UC12 and UC14.
- **S1 rewritten.** Why: each service now owns and restores its own data, so damaged state stops only the affected service (BR-18, S-13).
- **Aligned with the endpoint tables.** UC1 covers returning by e-mail; UC2, UC3 and UC11 state what the APIs return and accept; UC5 covers offline cart edits; UC6 adds the preview and confirmation and the lost reply; UC14 adds the current job, repeated requests and stale jobs. A table at the end maps use cases to endpoints.
- **Scope.** UC9, UC10 and UC15–UC17 are marked out of scope, because the final brief leaves out ratings, payments, promotions and administrator functions.
- **Open issues closed** where the API answers them (UC5, UC6).

Diagram: `diagrams/use-cases.puml`.

Operation contracts: `contracts.md`.

## Shared extensions

**S1 Damaged saved state** — Catalog, Ordering and Delivery each restore their own data from their own SQLite database when they start. On first start Catalog loads `restaurants.json`, Delivery loads `couriers.json`, and Ordering and Delivery each load their own copy of `districts.json`. If a service finds its state damaged, it reports the problem and does not start; it never works with partially loaded data. The other services keep running, and a use case that needs the stopped one continues as in S2. It applies to UC1–UC8 and UC11–UC14; the fully dressed ones list it as extension \*b. (BR-18, R-7)

**S2 A called service does not answer** — A service needs another one and gets no usable answer: it is stopped, the connection fails, the reply takes longer than 2 seconds (P-4) or it is an error such as 500.
1. The calling service refuses the operation (503) and saves no local change.
2. The console client shows one clear message and returns to the prompt. (BR-9)
3. The actor repeats the operation when the service runs again. (R-11)

Operations that do not need the stopped service keep working (R-10). A lost reply does not prove that the called service did nothing: it may already have saved its part. UC12 and UC14 say how a retry settles this. The same applies to the actor's view when the console client cannot reach the service it calls directly: the client reports it and the program continues.

## Brief use cases
**UC1 Identify the Customer** — *The Customer wants to save their information so that orders reach them correctly. So the Customer registers with name, e-mail and address, and the system keeps it and makes them the current Customer. Next time the e-mail alone is enough. A duplicate e-mail at registration, or an unknown one at login, is refused. (BR-8)*

**UC2 Browse restaurants** — *The Customer wants to see all the Restaurants in FoodFlow. So the system lists every Restaurant with its name, cuisine, district, open or closed state and delivery fee for the Customer's district. If the restaurant data cannot be fetched, see S2. (BR-10, BR-12)*

**UC3 Filter Restaurants** — *The Customer wants a specific kind of food or only the Restaurants in a district. The Customer gives a cuisine, a district or both and the system shows the Restaurants whose values contain the text, ignoring case, or reports that none were found. See S2.*

**UC4 View Menu** — *When the Customer has chosen a Restaurant, they want the Menu. So the system lists the items by category with their prices and marks the unavailable ones. See S2. (BR-17)*

**UC7 View Orders** — *The Customer asks for their previous Orders so the system lists each one with its number, Restaurant, total, status and the Courier if one is assigned. Only an order that reached acceptance needs a Courier lookup; if that lookup gets no answer, the list is refused (S2).*

**UC8 Check Order Status** — *After placing the order, the Customer wants to see whether it is still at the restaurant or on its way. The system presents the current status and who is carrying it, through the same order list as UC7, so S2 applies in the same way.*

**UC9 Review Restaurant** (out of scope) — *After a delivery, the Customer wants to share their opinion of the Restaurant.*

**UC10 Rate Courier** (out of scope) — *After a delivery, the Customer wants to rate the Courier who brought the order.*

**UC11 Manage Menu** — *The Owner logs in with the restaurant id and PIN and wants to keep the menu up to date. The Owner views the menu, adds a menu item (name, category, price), changes a price, or marks an item available or unavailable, only for their own restaurant. The change affects carts and future orders; placed orders keep their prices. (F8, BR-7, BR-17)*

**UC12 Process Order** — *The Owner lists the restaurant's PLACED orders and accepts one with a preparation time or rejects it with a reason. Later the Owner marks an accepted order READY. An accepted order is assigned to the nearest free online Courier, or waits. Fully dressed below. (F11, F13, BR-13, BR-14, BR-15)*

**UC13 Go Online/Offline** — *The Courier logs in with the courier id and PIN and goes online to receive jobs, or offline to stop. When the Courier goes online, the oldest waiting order is assigned to them. A Courier with a job cannot go offline. (F12, F13, BR-15, BR-16)*

**UC14 Deliver Order** — *The assigned Courier picks up a READY order at the restaurant and later delivers it. After the delivery the Courier is in the delivery district and gets the next waiting order. Fully dressed below. (F14, BR-14, BR-15, BR-16)*

**UC15 Oversee Restaurants, Couriers and Orders** (out of scope) — *The Platform Administrator always wants information about how the system is running. So the system presents the Restaurants, the Couriers and the Orders with their statuses, making a stalled Restaurant or a late delivery visible.*

**UC16 Configure Fees and Promotions** (out of scope) — *Over time, the Platform Administrator will need to configure the fee and make promotions for Customers. The system applies the updated settings to all orders placed after the change.*

**UC17 Apply Promotions** (out of scope) — *After the Customer adds items to the Cart, the system displays the available promotions. When the Customer selects a promotion, the system applies it and updates the Cart total, which is calculated from the item prices plus the computed fees, minus the promotion discount.*

## Fully dressed use cases

### UC5 Manage Cart

| Section                            | Content                                                                                                                                                                                                                                                                                                                                                                                                                         |
|------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Scope                              | FoodFlow system                                                                                                                                                                                                                                                                                                                                                                                                                 |
| Level                              | User goal                                                                                                                                                                                                                                                                                                                                                                                                                       |
| Primary actor                      | Customer                                                                                                                                                                                                                                                                                                                                                                                                                        |
| Stakeholders and interests         | **Customer:** checks the cart most of the time, adding and removing items, and wants to see the quantity next to the price, plus the delivery fee, as the total. **Restaurant:** wants to receive orders only from its own menu and not mixed with other menus; this is a business rule. **Platform administrator:** wants the cart to stay stable and consistent, so orders are priced correctly and passed on to Place Order. |
| Preconditions                      | UC1: a Customer is identified. UC4: the Customer is at a Restaurant's menu.                                                                                                                                                                                                                                                                                                                                                     |
| Success guarantee (postconditions) | BR-1: the menu item price is positive and the quantity is between 1 and 20.<br>BR-2: all lines come from one Restaurant only.<br>BR-3: there are never two lines for the same menu item.<br>BR-5: the subtotal comes from the lines, and subtotal plus delivery fee is shown as the total.                                                                                                                                      |
| Trigger                            | The Customer wants to add, change or remove items before ordering.                                                                                                                                                                                                                                                                                                                                                              |

**Main success scenario**

1. Customer wants to add a menu item with a quantity.
2. System checks that the quantity is within the allowed range and adds a cart line.
3. Customer asks to change the quantity.
4. System checks that the new quantity is within the allowed range, then changes it. (Repeat step 3 and 4 until quantity is same with Customer preference)
5. Customer wants to remove a cart line.
6. System removes the line from the cart.
7. Customer wants to view the cart.
8. System presents the item name, its price, the quantity and the line total for each cart line.

**Extensions**

- \*a. At any time, Customer enters an unknown command. System reports a message to the Customer. (BR-9)
- \*b. A service finds its saved state damaged at startup. It does not start (see S1). (BR-18)
- 2a. The quantity is not in the allowed range of 1 to 20. System refuses the addition and reports that the quantity must be between 1 and 20. (BR-1)
- 2b. Customer adds an item already in a line. System increases the quantity of the same line. (BR-3)
- 2b1. The increase might exceed 20, so the System refuses the addition. (BR-1)
- 2c. Customer adds an item from a different Restaurant's menu. System refuses the request and suggests emptying the cart to continue. (BR-2)
- 2c1. Customer empties the cart. System clears all the lines.
- 2c2. Customer keeps the cart. System changes nothing.
- 2d. The Restaurant is closed now. System refuses the addition and reports that the restaurant is closed. (BR-10)
- 2e. The menu item is unavailable. System refuses the addition and reports that the item is unavailable. (BR-17)
- 2f. The restaurant data does not answer. System refuses the addition and the cart is unchanged (S2).
- 4a. The new quantity is outside the range 1 to 20. System refuses the change. (BR-1)
- 6a. The cart has no line for the item the Customer wants. System reports that the item is not in the cart.
- 8a. The cart is empty. System reports that the cart is empty.
- 8b. The cart is not empty and current menu data does not answer. System cannot show the cart (S2). Changing a quantity, removing a line and emptying the cart still work.
- 8c. An item in the cart has become unavailable. System marks it so that the Customer can remove it. (BR-17)

**Special requirements**

- Prices must be shown with two decimals and with the suffix "TL". (BR-5)
- The system never terminates; it always reports to the Customer with a message saying what was wrong. (BR-9)

**Technology and data variations**

- The item and the quantity are typed as identifiers.
- Restaurants and menus belong to Catalog, which loads `restaurants.json` on first start and then uses its own database. (BR-18)
- Ordering saves the cart with the Customer and restores it after a restart. (BR-18)
- The cart is shown as a console table; the delivery fee is computed from the distance between the districts. (BR-12)

**Frequency of occurrence**

Very frequent: several times in every ordering session, and the most used use case of this iteration.

**Open issues**

- None. Emptying the cart is an operation of this use case, and a quantity of 0 is refused (BR-1); removing a line is its own step.


### UC6 Place Order

| Section                            | Content                                                                                                                                                                                                                                                                                 |
|------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Scope                              | FoodFlow system                                                                                                                                                                                                                                                                         |
| Level                              | User goal                                                                                                                                                                                                                                                                               |
| Primary actor                      | Customer                                                                                                                                                                                                                                                                                |
| Stakeholders and interests         | **Customer:** wants the order to reach their address, and wants proof of it in a receipt. **Restaurant:** wants a real and complete order with the items. **Courier:** wants the delivery address. **Platform administrator:** wants every order to be unique and traceable.            |
| Preconditions                      | UC1: a Customer is identified. UC5: the cart is not empty.                                                                                                                                                                                                                              |
| Success guarantee (postconditions) | BR-6: an order with a unique number and the status PLACED.<br>BR-5, BR-12: the total is subtotal plus a delivery fee computed from the distance.<br>BR-18: the order is stored in the SQLite database.<br>BR-7: the receipt is reported and the cart is empty; the order keeps the item names and prices recorded at placement, so a later menu change does not change its total. |
| Trigger                            | The Customer asks to place the order for the current cart.                                                                                                                                                                                                                              |

**Main success scenario**

1. Customer asks to place the order.
2. System checks that the Customer has a delivery address and that the cart is not empty.
3. System computes the delivery fee from the distance between the restaurant's district and the delivery district, adds it to the subtotal, presents the total in detail and asks the Customer to confirm.
4. System assigns a number to the order and sets the status.
5. System prints the receipt: order number, status, Restaurant, each order line with its line total, the subtotal and the delivery fee, the delivery address and the payment method.
6. System empties the cart.
7. Customer can view their order any time later (UC7).

**Extensions**

- \*a. The Customer abandons the operation or enters an unknown command. System reports it with an error. (BR-9)
- \*b. A service finds its saved state damaged at startup. It does not start (see S1). (BR-18)
- 2a. The cart is empty. System reports that the cart must contain at least one menu item. (BR-4)
- 2b. The Customer has no delivery address. System refuses to continue and asks them to complete the registration. (BR-4, UC1)
- 2c. The Restaurant is closed now. System refuses the order and reports that the restaurant is closed. (BR-10)
- 2d. The subtotal is below the Restaurant's minimum basket. System refuses the order and reports the minimum basket. (BR-11)
- 2e. An item in the cart has become unavailable. System refuses the order until the Customer removes it. (BR-17)
- 2f. Restaurant and menu data do not answer. System creates no order and keeps the cart (S2).
- 3a. The price is not positive or the quantity is not in the range. System stops placing the order and reports it. (BR-1)
- 3b. The Customer does not confirm. No order is created and the cart is kept.
- 4a. The order number is not greater than every number already given out, so it cannot be assigned. System reports it to the Customer. (BR-6)
- 5a. The order is stored but the reply with the receipt does not reach the Customer. System reports the failure; the Customer checks the order through UC7 before trying again.
- 7a. Customer cancels the order.
    1. The order is PLACED. System sets the status to CANCELLED. (BR-13, BR-14)
    2. The order is not PLACED (for example the Owner has already accepted it). System refuses the cancellation and the order keeps its status. (BR-13, BR-14)

**Special requirements**

- Order numbers are unique and increasing, also after a restart. (BR-6, BR-18)
- A rule violation never terminates the program. (BR-9)

**Technology and data variations list**

- Cash is the only payment method in this iteration.
- Orders are stored in the Ordering database and restored when Ordering starts. Ordering saves the order and empties the cart in one transaction. (BR-18)

**Frequency of occurrence**

Once at the end of each ordering session.

**Open issues**

- None. The client asks for confirmation in step 3.


### UC12 Process Order

| Section                            | Content                                                                                                                                                                                                                                                                     |
|------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Scope                              | FoodFlow system                                                                                                                                                                                                                                                             |
| Level                              | User goal                                                                                                                                                                                                                                                                   |
| Primary actor                      | Owner                                                                                                                                                                                                                                                                       |
| Stakeholders and interests         | **Owner:** wants to see new orders and decide quickly. **Customer:** wants a fast answer and, if rejected, a reason. **Courier:** wants a job only when one is free and the order is real.                                                                                    |
| Preconditions                      | The Owner is logged in with the restaurant id and PIN.                                                                                                                                                                                                                       |
| Success guarantee (postconditions) | BR-13: the order is ACCEPTED with a preparation time of 5–90 minutes, or REJECTED with a reason.<br>BR-14: an ACCEPTED order can later become READY.<br>BR-15: an ACCEPTED order is assigned to the nearest free online Courier, or waits.<br>BR-18: the change is stored. |
| Trigger                            | The Owner wants to handle the restaurant's new orders.                                                                                                                                                                                                                      |

**Main success scenario**

1. Owner asks for the restaurant's PLACED orders.
2. System lists each PLACED order with its number, order lines, total and delivery district.
3. Owner accepts an order with a preparation time.
4. System checks the order and the preparation time, sets the status to ACCEPTED and records the preparation time.
5. System assigns the order to the nearest online Courier without a job, measured from the Courier's district to the restaurant's district, and reports the Courier.
6. Owner marks the accepted order READY.
7. System sets the status to READY.

**Extensions**

- \*a. At any time, Owner enters an unknown command. System reports it and nothing changes. (BR-9)
- \*b. A service finds its saved state damaged at startup. It does not start (see S1). (BR-18)
- 2a. The restaurant has no PLACED orders. System reports that there are no new orders.
- 2b. Owner asks for all open orders instead. System lists the PLACED, ACCEPTED, READY and PICKED_UP orders.
- 2c. Such a list contains an accepted order and courier assignments do not answer. System refuses the list (S2); the PLACED list still works.
- 3a. Owner rejects the order with a reason instead.
    1. System checks that the order is PLACED and the reason is not empty, sets the status to REJECTED and stores the reason. (BR-13)
    2. The reason is empty. System refuses and asks for a reason.
- 4a. The order number is unknown or belongs to another restaurant. System refuses the request.
- 4b. The order is not PLACED. System refuses: only a PLACED order can be accepted or rejected. (BR-13, BR-14)
- 4c. The preparation time is not between 5 and 90 minutes. System refuses and the order stays PLACED. (BR-13)
- 4d. Courier assignment does not answer. System saves no acceptance and the order stays PLACED (S2). The acceptance is tried twice before it is refused. The Owner retries if the order is still PLACED; the same order number reuses any job or queue entry already made, so there is never a second job. (R-9, R-11)
- 4e. The order changes while it is being accepted, for example the Customer cancels it. System refuses the acceptance and the Owner refreshes the list. (BR-14)
- 5a. Two free Couriers are at the same distance. System assigns the one with the lowest courier id. (BR-15)
- 5b. No Courier is online and free. System keeps the order waiting and reports it; it is assigned when a Courier goes online or delivers. (BR-15)
- 7a. The order is not ACCEPTED. System refuses: only an ACCEPTED order can be marked READY. (BR-14)

**Special requirements**

- A refused operation leaves the order and the stored state unchanged. (BR-9)
- Preparation time is recorded and shown, not counted down.

**Technology and data variations**

- Ordering stores orders and statuses; Delivery stores courier assignments and the waiting queue, each in its own database. (BR-18)
- Delivery measures distances with its own copy of `districts.json`.

**Frequency of occurrence**

Several times for every order of the restaurant.

**Open issues**

- Should the Owner be able to change the preparation time after accepting?


### UC14 Deliver Order

| Section                            | Content                                                                                                                                                                                                                                   |
|------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Scope                              | FoodFlow system                                                                                                                                                                                                                           |
| Level                              | User goal                                                                                                                                                                                                                                 |
| Primary actor                      | Courier                                                                                                                                                                                                                                   |
| Stakeholders and interests         | **Courier:** wants to see the current job and finish it. **Customer:** wants the order delivered and the status up to date. **Owner:** wants the order to be taken only when READY.                                                       |
| Preconditions                      | UC13: the Courier is logged in, online and has a job. UC12: the order is assigned to this Courier.                                                                                                                                        |
| Success guarantee (postconditions) | BR-14: the order goes READY → PICKED_UP → DELIVERED.<br>BR-15: the Courier's current district is the delivery district, and the oldest waiting order is assigned to the Courier.<br>BR-16: the Courier has no job or exactly one new job.<br>BR-18: the change is stored. |
| Trigger                            | The Courier arrives at the restaurant to pick up the order.                                                                                                                                                                               |

**Main success scenario**

1. Courier picks up the order of the current job.
2. System checks that the order is assigned to this Courier and is READY, and sets the status to PICKED_UP.
3. Courier delivers the order and confirms the delivery.
4. System sets the status to DELIVERED, clears the Courier's job and sets the Courier's district to the delivery district.
5. System assigns the oldest waiting order to the Courier, if there is one, and reports it.

**Extensions**

- \*a. At any time, Courier enters an unknown command. System reports it and nothing changes. (BR-9)
- \*b. A service finds its saved state damaged at startup. It does not start (see S1). (BR-18)
- 1a. The Courier has no job. The current job view shows none, so there is nothing to pick up; an attempt on an unknown, waiting or other Courier's order is refused. (BR-16)
- 1b. Courier asks for the current job first. System shows the order status, restaurant and delivery address. If the order details do not answer, the request is refused (S2); with no job it works anyway.
- 2a. The order is assigned to another Courier. System refuses: only the assigned Courier can pick up the order. (BR-16)
- 2b. The order is not READY. System refuses: pick-up requires READY. (BR-14, BR-16)
- 2c. The order was cancelled or rejected while its acceptance was under way. System removes the job, frees the Courier, who may get the oldest waiting order, and reports it. This is the only refusal that changes saved data. (BR-13, BR-15)
- 2d. The order status does not answer on pick-up or delivery. Delivery saves no change (S2). The Courier repeats the request.
- 2e. The pick-up or delivery was already saved, fully or only on the order side because a reply was lost. System completes what is missing once and reports success. This applies to steps 1 and 3. (R-11)
- 4a. The order is assigned to another Courier. System refuses: only the assigned Courier can deliver the order. (BR-16)
- 4b. The order is not PICKED_UP. System refuses: only a picked-up order can be delivered. (BR-14)
- 5a. No order is waiting. System reports that the Courier is free. (BR-15)

**Special requirements**

- A refused operation leaves the order, the Courier and the stored state unchanged. (BR-9)

**Technology and data variations**

- Ordering stores order status; Delivery stores couriers (online state, district, job), jobs and the waiting queue, each in its own database. (BR-18)

**Frequency of occurrence**

Once for every accepted order.

**Open issues**

- Should a Courier be able to give a job back before pick-up?

## Use cases and endpoints

Matches the endpoint tables in [catalog.md](api/catalog.md), [ordering.md](api/ordering.md) and [delivery.md](api/delivery.md). "S2" names the service that is called and may not answer (503).

| Use case | Request from the console client | S2 |
|---|---|---|
| UC1 | Ordering `POST /customers`, `POST /customers/login` | — |
| UC2, UC3 | Ordering `GET /customers/{id}/restaurants` | Catalog |
| UC4 | Ordering `GET /customers/{id}/restaurants/{restaurantId}/menu` | Catalog |
| UC5 | Ordering `GET /customers/{id}/cart` (non-empty), `POST /customers/{id}/cart/items` | Catalog |
| UC5 | Ordering `PATCH`, `DELETE /customers/{id}/cart/items/{itemId}`, `DELETE /customers/{id}/cart` | — |
| UC6 | Ordering `GET /customers/{id}/cart` (preview), `POST /customers/{id}/orders` | Catalog |
| UC6 (7a) | Ordering `POST /orders/{id}/cancel` | — |
| UC7, UC8 | Ordering `GET /customers/{id}/orders` | Delivery, for orders that reached acceptance |
| UC11 | Catalog `POST /owners/login`, `GET`, `POST /restaurants/{id}/menu`, `PATCH /restaurants/{id}/menu/{itemId}` | — |
| UC12 | Catalog `POST /owners/login` | — |
| UC12 | Ordering `GET /restaurants/{id}/orders` | Delivery, for orders that reached acceptance |
| UC12 | Ordering `POST /orders/{id}/accept` | Delivery |
| UC12 | Ordering `POST /orders/{id}/reject`, `POST /orders/{id}/ready` | — |
| UC13 | Delivery `POST /couriers/login`, `POST /couriers/{id}/online`, `POST /couriers/{id}/offline` | — |
| UC14 (1b) | Delivery `GET /couriers/{id}/job` | Ordering, only with a job |
| UC14 | Delivery `POST /couriers/{id}/pickup/{orderId}`, `POST /couriers/{id}/deliver/{orderId}` | Ordering |

Calls between services, not started by an actor directly: Ordering to Catalog `GET /restaurants`, `GET /restaurants/{id}/menu`, `GET /restaurants/{id}/open`; Ordering to Delivery `POST /assignments`, `GET /assignments/{orderId}`; Delivery to Ordering `GET /orders/{id}/job`, `POST /orders/{id}/picked-up`, `POST /orders/{id}/delivered`.
