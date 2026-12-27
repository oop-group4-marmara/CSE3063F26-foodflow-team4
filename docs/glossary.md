# Glossary

**Change log (I2 → I3).**
- New terms for the service architecture: Service, Gateway, Endpoint, Timeout, Console client and Waiting entry.
- Job is now kept by the Delivery service and stays in its history after delivery.
- Payment, Payment method and Promotion no longer point to Iteration 3, because the final brief leaves them out.
- The naming conventions are now for Python.

Terms for FoodFlow. Use them everywhere.

Aliases explain common alternative names.

| Term             | Definition                                                                                                                                              | Notes / rules (BR-x)                 | Aliases              |
|------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------|----------------------|
| Address          | The district and street where the customer wants an order delivered.                                                                                    | BR-4, BR-12                          |                      |
| Cart             | The customer’s current selection of menu items with quantities, from a single restaurant.                                                               | BR-2, BR-3, BR-4, BR-7, BR-10, BR-17 | Basket               |
| Cart line        | One menu item and its quantity in a cart.                                                                                                               | BR-1, BR-3                           | Cart entry           |
| Category         | A group of menu items within a restaurant's menu.                                                                                                       |                                      |                      |
| Console client   | The program the user types commands into. It calls the services, prints the results and owns no data or rules.                                          | BR-9                                 | Client               |
| Courier          | A person who delivers orders; has a current district, an online state and at most one job.                                                              | BR-15, BR-16, BR-18                  | Delivery person      |
| Cuisine          | The type of food a restaurant offers.                                                                                                                   |                                      |                      |
| Customer         | A person who orders food through FoodFlow; identified by a unique e-mail address.                                                                       | BR-8                                 |                      |
| Delivery fee     | The amount charged for delivery: 15.00 TL plus 7.00 TL per started kilometre between the restaurant's and the delivery district; fixed at placement.    | BR-5, BR-12                          | Delivery charge      |
| Distance         | The road distance in kilometres between two districts (sameDistrictKm inside one district); used for the delivery fee and courier assignment.           | BR-12, BR-15                         |                      |
| District         | The area of the city where a restaurant, courier or delivery address is located, such as Kadıköy.                                                       | BR-12, BR-15                         |                      |
| E-mail address   | The customer's unique identifier in FoodFlow; it must contain `@`.                                                                                      | BR-8                                 | Email                |
| Endpoint         | One HTTP method and path that a service offers, such as `POST /orders/{id}/accept`.                                                                     |                                      | Route                |
| Gateway          | The interface through which the domain of one service asks another service, such as `DeliveryGateway` in Ordering.                                      | BR-10, BR-14, BR-15, BR-17           |                      |
| Invalid input    | An entered value or command that does not meet the system's requirements.                                                                               | BR-9                                 |                      |
| Job              | An order assigned to a courier, from the assignment until the delivery. A courier has at most one job that is not yet delivered.                        | BR-15, BR-16                         | Assignment           |
| Line total       | The unit price multiplied by quantity for one cart line or order line; order lines use the price recorded at placement.                                 | BR-5, BR-7                           |                      |
| Menu             | The collection of menu items offered by a restaurant.                                                                                                   |                                      |                      |
| Menu item        | Something a restaurant sells, with a name, a category, a price and an availability (available or unavailable).                                          | BR-1, BR-7, BR-17                    | Dish                 |
| Minimum basket   | The minimum subtotal required to place an order with a restaurant.                                                                                      | BR-11                                | Minimum order amount |
| Online / Offline | A courier's availability for new jobs; a courier with a job cannot go offline.                                                                          | BR-15, BR-16                         |                      |
| Opening hours    | The time interval per weekday in which a restaurant accepts carts and orders; a missing day means closed, an interval may run past midnight.            | BR-10                                | Working hours        |
| Order            | A confirmed request to deliver the contents of a cart to an address; has a number, a status, a fee and a total. Its courier is known from its job.      | BR-4, BR-5, BR-6, BR-7, BR-14, BR-15 |                      |
| Order line       | A record of an ordered menu item's name, unit price and quantity at the time of placement.                                                              | BR-7, BR-17                          | Order entry          |
| Order number     | A unique, increasing number assigned to an order when it is placed.                                                                                     | BR-6                                 | Order ID             |
| Order status     | Where an order is in its life cycle: PLACED, ACCEPTED, READY, PICKED_UP, DELIVERED, REJECTED or CANCELLED; REJECTED, CANCELLED and DELIVERED are final. | BR-6, BR-14                          |                      |
| Owner            | The person who manages one restaurant's menu and orders; identifies with the restaurant id and a PIN.                                                   | BR-13                                | Restaurant owner     |
| Payment          | The settlement of an order, always in cash when the order is delivered.                                                                                 |                                      |                      |
| Payment method   | The way an order is paid for; cash on delivery is the only method.                                                                                      |                                      |                      |
| PIN              | The secret number with which an owner or a courier identifies in the console.                                                                           |                                      |                      |
| Preparation time | The 5–90 minutes in which the owner promises to have an accepted order ready; recorded and shown, not counted down.                                     | BR-13                                | Prep time            |
| Promotion        | A rule that reduces the price of an order or of items: coupons, campaigns, free delivery. Out of scope.                                                 |                                      | Discount offer       |
| Quantity         | The whole number of units of a menu item in a cart line or order line; cart line quantities range from 1 to 20.                                         | BR-1, BR-3                           | Item count           |
| Receipt          | The confirmation printed after an order is successfully placed.                                                                                         |                                      | Order confirmation   |
| Rejection reason | The text with which an owner rejects a PLACED order.                                                                                                    | BR-13                                |                      |
| Restaurant       | A business that offers a menu, has a cuisine, a district, opening hours and a minimum basket.                                                           | BR-10, BR-11                         |                      |
| Service          | A separate program with its own port, rules and data: Catalog (8001), Ordering (8002) or Delivery (8003).                                               | BR-18                                | Microservice         |
| Subtotal         | The sum of all line totals in a cart or order, before the delivery fee.                                                                                 | BR-5, BR-11                          | Food subtotal        |
| Timeout          | The longest time a service waits for an answer from another service. After it, the operation is refused and the caller saves nothing.                    |                                      |                      |
| Total            | The full amount the customer owes for the cart or order: subtotal plus delivery fee.                                                                    | BR-5, BR-7                           |                      |
| Waiting entry    | An accepted order that waits in Delivery because no courier is free. The oldest one is assigned first.                                                  | BR-15                                | Waiting order        |

## Naming conventions

Join multiword terms when writing Python names, for example `MenuItem` and `order_line`.

- **Classes and enums:** Use singular PascalCase names, such as `Customer`, not `Customers`.
- **Functions and methods:** Use snake_case names, usually starting with a verb, such as `add_item` and `place_order`.
- **Attributes, parameters and variables:** Use descriptive snake_case names, such as `quantity`.
- **Lists:** Use plural snake_case names, such as `menu_items`.
- **Constants and enum values:** Use UPPER_SNAKE_CASE names, such as `PLACED`.
- **Private names:** Start with one underscore, such as `_status`.
- **Packages and modules:** Use lowercase snake_case names, such as `foodflow_ordering` and `menu_item.py`. Related classes can share a module.
- **JSON fields:** Use camelCase names, such as `restaurantId`.
