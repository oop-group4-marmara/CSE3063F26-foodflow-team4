# Vision and scope (Iteration 2)

#### Problem statement
Customers can't compare restaurants, restaurants lose orders, and couriers can't find delivery jobs. FoodFlow connects all three and keeps every order traceable from placement to delivery.

#### Actors
- **Customer:** finds a meal quickly, sees the full price before ordering, can cancel a PLACED order and follows its status.
- **Restaurant owner:** maintains the menu, accepts (with a preparation time) or rejects orders, and marks them READY.
- **Courier:** goes online or offline, is assigned deliveries automatically, picks up and delivers orders.
- **Platform administrator:** oversees the platform, configures fees and promotions (later iteration).

#### Key features (whole product)
Customers browse, order, pay, track and rate; owners manage menus and orders; couriers are assigned deliveries automatically at a distance-based fee; administrators oversee the platform.

#### Iteration 2 scope
- **F8 Manage the menu:** the owner logs in (restaurant id and PIN), adds an item, changes a price, marks an item available or unavailable.
- **F9 Opening hours / F10 Minimum basket:** open/closed shown in listings; a closed restaurant cannot be ordered from; an order needs the minimum basket.
- **F11 Accept or reject:** the owner lists new orders, accepts with 5–90 minutes or rejects with a reason, marks READY; the customer may cancel a PLACED order.
- **F12–F14 Couriers:** a courier logs in (id and PIN), goes online or offline, is automatically assigned an accepted order (nearest free courier), picks it up and delivers it.
- **F15 Distance-based fee:** 15.00 TL + 7.00 TL per started km between districts, fixed at placement.
- **F16 Order status:** customers, owners and couriers see their orders and jobs.
- **F17 Persistence:** customers, orders, menu changes and couriers survive a restart through our own DAL.
- **F18 Logging:** every operation and refusal is written to `logs/foodflow.log`.

**Out of scope (Iteration 3):** non-cash payments, promotions, notifications, ratings, administrator functions. The owner marks READY by hand.

#### Assumptions and constraints
**Assumptions**: Customers are identified by a unique e-mail (BR-8), owners and couriers by id and PIN, with one user active at a time and all orders cash on delivery.

**Constraints**: Java 21 console application with Maven, Gson and JUnit, state persisted in SQLite, three tiers `ui → domain ← dal`, no ORM, and design committed before code (tags i2-design, iteration-2).
