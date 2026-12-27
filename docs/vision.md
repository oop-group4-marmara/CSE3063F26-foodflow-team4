# Vision and scope (Iteration 3)

**Change log (I2 → I3).**
- The Java console application is now three Python services (Catalog, Ordering, Delivery) and a console client. The features for the users stay the same.
- Added the goals of the service architecture: each service runs and stores its data alone, a stopped service does not crash the others, and one command starts everything.
- Payments, promotions, notifications, ratings and administrator functions were planned for Iteration 3, but the final brief leaves them out.

#### Problem statement
Customers can't compare restaurants, restaurants lose orders, and couriers can't find delivery jobs. FoodFlow connects all three and keeps every order traceable from placement to delivery.

#### Actors
- **Customer:** finds a meal quickly, sees the full price before ordering, can cancel a PLACED order and follows its status.
- **Restaurant owner:** maintains the menu, accepts (with a preparation time) or rejects orders, and marks them READY.
- **Courier:** goes online or offline, is assigned deliveries automatically, picks up and delivers orders.
- **Platform administrator:** oversees the platform, configures fees and promotions (out of scope).

#### Key features
- **F1–F7 Order food:** the customer registers, browses and filters restaurants, views a menu, manages a cart, places an order and gets a receipt.
- **F8 Manage the menu:** the owner logs in (restaurant id and PIN), adds an item, changes a price, marks an item available or unavailable.
- **F9 Opening hours / F10 Minimum basket:** open/closed shown in listings; a closed restaurant cannot be ordered from; an order needs the minimum basket.
- **F11 Accept or reject:** the owner lists new orders, accepts with 5–90 minutes or rejects with a reason, marks READY; the customer may cancel a PLACED order.
- **F12–F14 Couriers:** a courier logs in (id and PIN), goes online or offline, is automatically assigned an accepted order (nearest free courier), picks it up and delivers it.
- **F15 Distance-based fee:** 15.00 TL + 7.00 TL per started km between districts, fixed at placement.
- **F16 Order status:** customers, owners and couriers see their orders and jobs.
- **F17 Persistence:** each service saves its own data and restores it after a restart.
- **F18 Logging:** each service writes every request and refusal to its own file, such as `logs/ordering.log`.

#### Iteration 3 scope
- **Catalog (8001)** owns restaurants, opening hours and menus. **Ordering (8002)** owns customers, carts and orders. **Delivery (8003)** owns couriers, jobs and the waiting queue. The console client owns no data.
- The services talk to each other over HTTP. If a service does not answer, the user gets a clear message and nothing is half-saved.

**Out of scope:** payments other than cash, promotions, notifications, ratings, administrator functions, a graphical interface, an API gateway, and authentication beyond the PINs.

#### Assumptions and constraints
**Assumptions**: Customers are identified by a unique e-mail (BR-8), owners and couriers by id and PIN. All orders are cash on delivery. All services run on one computer.

**Constraints**: Python 3.12+ with type hints, FastAPI and `httpx`, one SQLite file per service, three tiers `api → domain ← dal` in every service, no ORM, and design committed before code (tag iteration-3).
