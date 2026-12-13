# Operation Contracts (Iteration 2)

System operation contracts derived from the Iteration 2 System Sequence Diagrams (`diagrams/ssd-*.puml`) and aligned with `glossary.md` (`BR-1`–`BR-18`).

---

## Contract CO1: addItem
| Field | Specification |
| :--- | :--- |
| **Operation** | `addItem(itemId, quantity)` |
| **Cross-references** | UC5 Manage Cart (`F5`, `F9`, `BR-1`, `BR-2`, `BR-3`, `BR-5`, `BR-10`, `BR-17`) |
| **Pre-conditions** | A Customer is identified and active; Customer is viewing a Restaurant's Menu; `itemId` identifies an available Menu item (`available == true`) on that Restaurant's Menu; the Restaurant is open at current `Clock` (`BR-10`); `quantity` is between 1 and 20 (`BR-1`); the Cart is empty or its existing Cart lines belong to the same Restaurant (`BR-2`). |
| **Post-conditions** | • If the Cart had no Cart line for `itemId`: a Cart line `cl` was created, associated with the Cart and Menu item, with `cl.quantity = quantity`.<br>• Otherwise: `cl.quantity` was incremented by `quantity` (total ≤ 20, `BR-3`).<br>• If the Cart had no Restaurant, it was associated with the Restaurant.<br>• `cl.lineTotal` was updated to `unitPrice * cl.quantity`, `Cart.subtotal` to the sum of line totals, and `Cart.total` to `subtotal + deliveryFee` (`BR-5`, `BR-12`). |

---

## Contract CO2: placeOrder
| Field | Specification |
| :--- | :--- |
| **Operation** | `placeOrder()` |
| **Cross-references** | UC6 Place Order (`F6`, `F9`, `F10`, `F15`, `F17`, `BR-4`–`BR-7`, `BR-10`–`BR-12`, `BR-17`, `BR-18`) |
| **Pre-conditions** | Customer is identified and has a delivery Address (`BR-4`); Cart has at least one Cart line (`BR-4`); all Cart lines belong to one open Restaurant (`BR-2`, `BR-10`); every referenced Menu item is still available (`BR-17`); `Cart.subtotal >= Restaurant.minimumBasket` (`BR-11`). |
| **Post-conditions** | • An Order `o` was created and associated with the Customer and Restaurant, with `o.deliveryAddress` set to Customer's Address.<br>• For each Cart line, an Order line `ol` was created and associated with `o`, copying `itemName`, `unitPrice`, and `quantity` at placement time so future menu edits do not alter `o` (`BR-7`, `BR-17`).<br>• `o.orderNumber` was set to a strictly increasing integer (`BR-6`); `o.status` was set to `PLACED`; `o.paymentMethod` was set to cash on delivery.<br>• `o.deliveryFee` was fixed to `15.00 + 7.00 * ceil(distanceKm)` (`BR-12`), `o.subtotal` to sum of `ol.lineTotal`, and `o.total` to `o.subtotal + o.deliveryFee` (`BR-5`).<br>• `o` was persisted in SQLite (`BR-18`), and all Cart lines were removed from the Cart. |

---

## Contract CO3: cancelOrder
| Field | Specification |
| :--- | :--- |
| **Operation** | `cancelOrder(orderNumber)` |
| **Cross-references** | UC6 Place Order ext. 7a (`F11`, `BR-13`, `BR-14`, `BR-18`) |
| **Pre-conditions** | Customer is identified; `orderNumber` identifies an Order belonging to the Customer; `Order.status == PLACED` (`BR-13`). |
| **Post-conditions** | • `Order.status` was changed to `CANCELLED` (final state, `BR-14`).<br>• Updated Order state was persisted in SQLite (`BR-18`). |

---

## Contract CO4: addMenuItem
| Field | Specification |
| :--- | :--- |
| **Operation** | `addMenuItem(name, category, price)` |
| **Cross-references** | UC11 Manage Menu (`F8`, `F17`, `BR-1`, `BR-17`, `BR-18`) |
| **Pre-conditions** | Owner is authenticated for a Restaurant; `name` and `category` are non-blank; `price > 0` (`BR-1`). |
| **Post-conditions** | • A new Menu item `mi` was created with a unique item ID, `mi.name = name`, `mi.category = category`, `mi.price = price`, and `mi.available = true`.<br>• `mi` was added to the Owner's Restaurant Menu and persisted in SQLite (`BR-18`). |

---

## Contract CO5: updateItemPrice
| Field | Specification |
| :--- | :--- |
| **Operation** | `updateItemPrice(itemId, newPrice)` |
| **Cross-references** | UC11 Manage Menu (`F8`, `F17`, `BR-1`, `BR-7`, `BR-17`, `BR-18`) |
| **Pre-conditions** | Owner is authenticated; `itemId` belongs to the Owner's Restaurant Menu; `newPrice > 0` (`BR-1`). |
| **Post-conditions** | • `MenuItem.price` was updated to `newPrice` and persisted in SQLite (`BR-18`).<br>• Existing Orders retained their placement-time snapshot prices (`BR-7`, `BR-17`). |

---

## Contract CO6: setItemAvailability
| Field | Specification |
| :--- | :--- |
| **Operation** | `setItemAvailability(itemId, available)` |
| **Cross-references** | UC11 Manage Menu (`F8`, `F17`, `BR-17`, `BR-18`) |
| **Pre-conditions** | Owner is authenticated; `itemId` belongs to the Owner's Restaurant Menu. |
| **Post-conditions** | • `MenuItem.available` was updated to `available` and persisted in SQLite (`BR-17`, `BR-18`). |

---

## Contract CO7: acceptOrder
| Field | Specification |
| :--- | :--- |
| **Operation** | `acceptOrder(orderNumber, preparationMinutes)` |
| **Cross-references** | UC12 Process Order (`F11`, `F13`, `F17`, `BR-13`–`BR-15`, `BR-18`) |
| **Pre-conditions** | Owner is authenticated; `orderNumber` belongs to the Owner's Restaurant; `Order.status == PLACED` (`BR-14`); `5 <= preparationMinutes <= 90` (`BR-13`). |
| **Post-conditions** | • `Order.status` was changed to `ACCEPTED`, `Order.preparationMinutes` to `preparationMinutes`, and `Order.acceptedAt` to current `Clock` (`BR-13`).<br>• If at least one Courier is online with no active Job (`BR-15`, `BR-16`): the Courier nearest to the Restaurant's District (tie-broken by lowest Courier ID) was associated with `Order`, and `Courier.activeOrderId` was set to `orderNumber`.<br>• Otherwise: `Order` remained unassigned in `ACCEPTED` status in the waiting queue (`BR-15`).<br>• Order and Courier changes were persisted in SQLite (`BR-18`). |

---

## Contract CO8: rejectOrder
| Field | Specification |
| :--- | :--- |
| **Operation** | `rejectOrder(orderNumber, reason)` |
| **Cross-references** | UC12 Process Order ext. 3a (`F11`, `F17`, `BR-13`, `BR-14`, `BR-18`) |
| **Pre-conditions** | Owner is authenticated; `orderNumber` belongs to the Owner's Restaurant; `Order.status == PLACED` (`BR-14`); `reason` is non-blank (`BR-13`). |
| **Post-conditions** | • `Order.status` was changed to `REJECTED` (final state, `BR-14`) and `Order.rejectionReason` was set to `reason` (`BR-13`).<br>• Updated Order was persisted in SQLite (`BR-18`). |

---

## Contract CO9: markOrderAsReady
| Field | Specification |
| :--- | :--- |
| **Operation** | `markOrderAsReady(orderNumber)` |
| **Cross-references** | UC12 Process Order (`F11`, `F17`, `BR-14`, `BR-18`) |
| **Pre-conditions** | Owner is authenticated; `orderNumber` belongs to the Owner's Restaurant; `Order.status == ACCEPTED` (`BR-14`). |
| **Post-conditions** | • `Order.status` was changed to `READY` (`BR-14`) and persisted in SQLite (`BR-18`). |

---

## Contract CO10: setOnlineStatus
| Field | Specification |
| :--- | :--- |
| **Operation** | `setOnlineStatus(online)` |
| **Cross-references** | UC13 Go Online/Offline (`F12`, `F13`, `F17`, `BR-15`, `BR-16`, `BR-18`) |
| **Pre-conditions** | Courier is authenticated; if `online == false`, Courier has no active Job (`BR-16`). |
| **Post-conditions** | • `Courier.online` was updated to `online`.<br>• If `online == true`, Courier had no active Job, and at least one `ACCEPTED` Order was waiting without a Courier: the oldest waiting Order (by `acceptedAt` / FIFO) was assigned to this Courier (`BR-15`, `BR-16`).<br>• Courier and Order states were persisted in SQLite (`BR-18`). |

---

## Contract CO11: pickUpOrder & deliverOrder
| Field | Specification |
| :--- | :--- |
| **Operation** | `pickUpOrder(orderNumber)` / `deliverOrder(orderNumber)` |
| **Cross-references** | UC14 Deliver Order (`F14`, `F17`, `BR-14`–`BR-16`, `BR-18`) |
| **Pre-conditions** | Courier is authenticated and online; `orderNumber` is the Courier's active Job (`BR-16`); for pickup: `Order.status == READY` (`BR-14`, `BR-16`); for delivery: `Order.status == PICKED_UP` (`BR-14`). |
| **Post-conditions** | • On `pickUpOrder`: `Order.status` changed to `PICKED_UP` (`BR-14`) and persisted in SQLite (`BR-18`).<br>• On `deliverOrder`: `Order.status` changed to `DELIVERED` (final state), Courier's active Job was cleared, and `Courier.district` was updated to `Order.deliveryAddress.district` (`BR-15`). If a waiting `ACCEPTED` Order existed, the oldest waiting Order was immediately assigned to this Courier (`BR-15`, `BR-16`). All changes persisted in SQLite (`BR-18`). |