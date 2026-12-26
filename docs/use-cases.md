# Use-case model

Diagram: `diagrams/use-cases.puml`.

Operation contracts: `contracts.md`.

## Shared extension: damaged saved state

**S1 Damaged saved state** — When the program starts, the System restores the customers, orders, menu changes and couriers from the SQLite database. Missing state means "nothing yet". If the saved state is damaged, the System reports the problem and stops before any user can log in or work; it never starts with partially loaded data. It applies to every use case that works with saved data (UC5, UC6, UC7, UC8, UC11, UC12, UC13, UC14); the fully dressed ones list it as extension \*b. (BR-18, R-7)

## Brief use cases
**UC1 Identify the Customer** — *The Customer wants to save their information so that orders reach them correctly. So the Customer registers with name, e-mail and address, and the system keeps it and makes them the current Customer. Next time the e-mail alone is enough.*

**UC2 Browse restaurants** — *The Customer wants to see all the Restaurants in FoodFlow. So the system lets the Customer browse every Restaurant with its name, cuisine, district and delivery fee.*

**UC3 Filter Restaurants** — *The Customer wants a specific kind of food or only the Restaurants in their own district. The Customer gives a cuisine, a district or both and the system shows the matching Restaurants.*

**UC4 View Menu** — *When the Customer has chosen a Restaurant, they want the Menu. So the system provides it. The Menu lists the items by category with their prices plus the delivery fee.*

**UC7 View Orders** — *The Customer asks for their previous Orders so the system lists each one with its number, Restaurant, total and status.*

**UC8 Check Order Status** — *After placing the order, the Customer wants to see the status of the Order. Whether it is still at the restaurant or in delivery progress. The system presents its current status and who is carrying it.*

**UC11 Manage Menu** — *The Owner logs in with the restaurant id and PIN and wants to keep the menu up to date. The Owner adds a menu item (name, category, price), changes a price, or marks an item available or unavailable. The change affects only carts and future orders; placed orders keep their prices. (F8, BR-17)*

**UC12 Process Order** — *The Owner lists the restaurant's PLACED orders and accepts one with a preparation time or rejects it with a reason. Later the Owner marks an accepted order READY. An accepted order is assigned to the nearest free online Courier, or waits. Fully dressed below. (F11, F13, BR-13, BR-14, BR-15)*

**UC13 Go Online/Offline** — *The Courier logs in with the courier id and PIN and goes online to receive jobs, or offline to stop. When the Courier goes online, the oldest waiting order is assigned to them. A Courier with a job cannot go offline. (F12, F13, BR-15, BR-16)*

**UC14 Deliver Order** — *The assigned Courier picks up a READY order at the restaurant and later delivers it. After the delivery the Courier is in the delivery district and gets the next waiting order. Fully dressed below. (F14, BR-14, BR-15, BR-16)*

**UC15 Oversee Restaurants, Couriers and Orders** — *The Platform Administrator always wants information about how the system is running. So the system presents the Restaurants, the Couriers and the Orders with their statuses, making a stalled Restaurant or a late delivery visible.*

**UC16 Configure Fees and Promotions** — *Over time, the Platform Administrator will need to configure the fee and make promotions for Customers. The system applies the updated settings to all orders placed after the change.*

**UC17 Apply Promotions** — *After the Customer adds items to the Cart, the system displays the available promotions. When the Customer selects a promotion, the system applies it and updates the Cart total, which is calculated from the item prices plus the computed fees, minus the promotion discount.*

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
- \*b. The saved state is damaged at startup. System reports it and does not start (see S1). (BR-18)
- 2a. The quantity is not in the allowed range of 1 to 20. System refuses the addition and reports that the quantity must be between 1 and 20. (BR-1)
- 2b. Customer adds an item already in a line. System increases the quantity of the same line. (BR-3)
- 2b1. The increase might exceed 20, so the System refuses the addition. (BR-1)
- 2c. Customer adds an item from a different Restaurant's menu. System refuses the request and suggests emptying the cart to continue. (BR-2)
- 2c1. Customer empties the cart. System clears all the lines.
- 2c2. Customer keeps the cart. System changes nothing.
- 2d. The Restaurant is closed now. System refuses the addition and reports that the restaurant is closed. (BR-10)
- 2e. The menu item is unavailable. System refuses the addition and reports that the item is unavailable. (BR-17)
- 4a. The new quantity is outside the range 1 to 20. System refuses the change. (BR-1)
- 6a. The cart has no line for the item the Customer wants. System reports that the item is not in the cart.
- 8a. The cart is empty. System reports that the cart is empty.

**Special requirements**

- Prices must be shown with two decimals and with the suffix "TL". (BR-5)
- The system never terminates; it always reports to the Customer with a message saying what was wrong. (BR-9)

**Technology and data variations**

- The item and the quantity are typed as identifiers.
- The Restaurants and their reference data come from `restaurants.json`; menu changes are stored in the SQLite database. (BR-18)
- Ordering saves the cart with the Customer and restores it after a restart. (BR-18)
- The cart is shown as a console table; the delivery fee is computed from the distance between the districts. (BR-12)

**Frequency of occurrence**

Very frequent: several times in every ordering session, and the most used use case of this iteration.

**Open issues**

- Should "empty the cart" be a step of this use case, or a dependent use case of its own?
- Should a quantity of 0 be accepted as removing the line, or refused by BR-1?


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
3. System computes the delivery fee from the distance between the restaurant's district and the delivery district, adds it to the subtotal, and presents the total in detail.
4. System assigns a number to the order and sets the status.
5. System prints the receipt: order number, status, Restaurant, each order line with its line total, the subtotal and the delivery fee, the delivery address and the payment method.
6. System empties the cart.
7. Customer can view their order any time later (UC7).

**Extensions**

- \*a. The Customer abandons the operation or enters an unknown command. System reports it with an error. (BR-9)
- \*b. The saved state is damaged at startup. System reports it and does not start (see S1). (BR-18)
- 2a. The cart is empty. System reports that the cart must contain at least one menu item. (BR-4)
- 2b. The Customer has no delivery address. System refuses to continue and asks them to complete the registration. (BR-4, UC1)
- 2c. The Restaurant is closed now. System refuses the order and reports that the restaurant is closed. (BR-10)
- 2d. The subtotal is below the Restaurant's minimum basket. System refuses the order and reports the minimum basket. (BR-11)
- 2e. An item in the cart has become unavailable. System refuses the order until the Customer removes it. (BR-17)
- 3a. The price is not positive or the quantity is not in the range. System stops placing the order and reports it. (BR-1)
- 4a. The order number is not greater than every number already given out, so it cannot be assigned. System reports it to the Customer. (BR-6)
- 5a. The receipt cannot be shown although the order number and the status are fine. System reports that the receipt is unavailable and that the Customer can see the order through UC7.
- 7a. Customer cancels the order.
    1. The order is PLACED. System sets the status to CANCELLED. (BR-13, BR-14)
    2. The order is not PLACED (for example the Owner has already accepted it). System refuses the cancellation and the order keeps its status. (BR-13, BR-14)

**Special requirements**

- Order numbers are unique and increasing, also after a restart. (BR-6, BR-18)
- A rule violation never terminates the program. (BR-9)

**Technology and data variations list**

- Cash is the only payment method in this iteration.
- Orders are stored in the SQLite database and restored when the program starts. (BR-18)

**Frequency of occurrence**

Once at the end of each ordering session.

**Open issues**

- Should the System ask for an explicit confirmation between step 3 and step 4?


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
- \*b. The saved state is damaged at startup. System reports it and does not start (see S1). (BR-18)
- 2a. The restaurant has no PLACED orders. System reports that there are no new orders.
- 3a. Owner rejects the order with a reason instead.
    1. System checks that the order is PLACED and the reason is not empty, sets the status to REJECTED and stores the reason. (BR-13)
    2. The reason is empty. System refuses and asks for a reason.
- 4a. The order number is unknown or belongs to another restaurant. System refuses the request.
- 4b. The order is not PLACED. System refuses: only a PLACED order can be accepted or rejected. (BR-13, BR-14)
- 4c. The preparation time is not between 5 and 90 minutes. System refuses and the order stays PLACED. (BR-13)
- 5a. Two free Couriers are at the same distance. System assigns the one with the lowest courier id. (BR-15)
- 5b. No Courier is online and free. System keeps the order waiting and reports it; it is assigned when a Courier goes online or delivers. (BR-15)
- 7a. The order is not ACCEPTED. System refuses: only an ACCEPTED order can be marked READY. (BR-14)

**Special requirements**

- A refused operation leaves the order and the stored state unchanged. (BR-9)
- Preparation time is recorded and shown, not counted down.

**Technology and data variations**

- Orders, statuses and courier assignments are stored in the SQLite database. (BR-18)
- The distances between districts come from `districts.json`.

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
- \*b. The saved state is damaged at startup. System reports it and does not start (see S1). (BR-18)
- 1a. The Courier has no job. System reports that there is nothing to pick up. (BR-16)
- 2a. The order is assigned to another Courier. System refuses: only the assigned Courier can pick up the order. (BR-16)
- 2b. The order is not READY. System refuses: pick-up requires READY. (BR-14, BR-16)
- 4a. The order is assigned to another Courier. System refuses: only the assigned Courier can deliver the order. (BR-16)
- 4b. The order is not PICKED_UP. System refuses: only a picked-up order can be delivered. (BR-14)
- 5a. No order is waiting. System reports that the Courier is free. (BR-15)

**Special requirements**

- A refused operation leaves the order, the Courier and the stored state unchanged. (BR-9)

**Technology and data variations**

- Orders and couriers (online state, district, job) are stored in the SQLite database. (BR-18)

**Frequency of occurrence**

Once for every accepted order.

**Open issues**

- Should a Courier be able to give a job back before pick-up?
