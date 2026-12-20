# Catalog API · Iteration 3 (D3)

**FastAPI · port 8001** · [Service boundaries](../service-decomposition.md) · [Python DCD](../diagrams/dcd-catalog.puml) · [Requirements](../supplementary-spec.md#f-functionality)

**Change log (I2 → I3).** HTTP requests replace the static `Restaurant` lookups and the owner console calls of the Java application. Catalog owns restaurants, opening hours, minimum baskets, owner PINs and menus with current prices and availability. It calls no other service. The flat Iteration 1 delivery fee and the unused city field are dropped, because Ordering calculates the fee from district distances (BR-12).

## How to read the tables

- Send UTF-8 JSON. Each `In` type is a Pydantic request body. Braces list the JSON fields. A dash means no body. Names in the success column refer to the [JSON fields](#json-fields) below.
- In every path, `{id}` is a restaurant ID such as `R01` and `{itemId}` is a menu item ID such as `R01-04`.
- Owner login returns the restaurant ID. The client sends that ID as `X-Restaurant-Id` on **all owner requests**, as for Ordering. Catalog checks that the header matches the restaurant in the path. Catalog alone verifies the PIN and never returns it.
- A refusal returns `{"detail":"…"}` with one actionable message. **400** covers malformed input on every route (including FastAPI validation errors), **401** a wrong restaurant ID or PIN at login, **404** a missing or out-of-scope resource. Catalog calls no other service, so it never returns 503. Refusals leave stored data unchanged.
- Each router parses the request, calls one domain method and maps the result. Log every request and refusal in `logs/catalog.log` using the route, outcome and reason. Omit PINs and request bodies.

## Restaurants and menus

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| GET | `/restaurants` | Optional query `cuisine`, `district` | 200 `Listing[]` in ID order, possibly `[]` | 400 invalid filter |
| GET | `/restaurants/{id}/menu` | — | 200 `Menu` grouped by category | 400 invalid ID, 404 restaurant |
| GET | `/restaurants/{id}/open` | Optional query `at`, an ISO 8601 local date-time | 200 `OpenStatus` | 400 invalid ID or time, 404 restaurant |

**Browsing (F-3–F-5).** A filter matches when the restaurant's cuisine or district contains the text, ignoring case. A blank filter does not restrict the result. Both filters apply when both are given. An empty result is a 200 with `[]`, so the client can print "no restaurants found" (F-4). Listings and menus report `open` at the injected clock time. The menu lists every item, including unavailable ones, so the client can mark them (F-5). Categories and items keep their catalog order.

**Opening hours (F-19–F-20, BR-10).** `GET /restaurants/{id}/open` answers at `at`, or at the clock time when `at` is missing. Ordering always sends its own clock time. A restaurant is open from the start time of the current day's interval up to, but not including, its end time. A day without an interval is closed. An interval whose end is before its start runs past midnight. For example, `11:30-00:30` on Friday is open at Saturday 00:15 and closed at Saturday 00:30. Catalog only answers the question. Ordering refuses the cart change or the order (F-20).

## Owner operations

| Method | Path | Request | Success | Errors |
| --- | --- | --- | --- | --- |
| POST | `/owners/login` | `OwnerLoginIn` `{restaurantId, pin}` | 200 `Owner` | 400 blank ID or PIN, 401 wrong ID or PIN |
| POST | `/restaurants/{id}/menu` | Owner header and `NewItemIn` `{name, category, price}` | 201 `Item` with a new `itemId` | 400 blank name or category, price not above 0, invalid header, 404 restaurant or scope mismatch |
| PATCH | `/restaurants/{id}/menu/{itemId}` | Owner header and `ItemChangeIn` `{price?, available?}`, at least one field | 200 updated `Item` | 400 no field, price not above 0, invalid header, 404 restaurant, item or scope mismatch |

**Owner login (F-16).** A wrong restaurant ID and a wrong PIN return the same message, `{"detail":"Wrong restaurant ID or PIN."}`, so the reply does not reveal which one was wrong.

**Menu management (F-17, BR-17).** A new item gets the next free ID of the form `R01-07`, is available and appears at the end of its category. A price change and an availability change apply to the item in the path only, so an owner can affect only their own restaurant. Marking an item with its current availability again succeeds and changes nothing. These are the live values of BR-17. Ordering copies the name and unit price into each order line at placement (BR-7), so a later edit never changes a placed order.

## JSON fields

IDs are strings. `open` and `available` are booleans. Times are ISO 8601 local date-times without an offset, such as `"2026-11-20T21:30"`. Amounts are decimal strings in TL with two fractional digits, such as `"140.00"`. A question mark marks an optional request field. Lists use `[]`. Each shape maps to its `Out` model in the DCD, for example `MenuOut` for `Menu`.

| Shape | Fields |
| --- | --- |
| `Listing` | `restaurantId, name, district, cuisine, open, minimumBasket` |
| `Item` | `itemId, name, category, price, available` |
| `Menu` | `restaurant: Listing` and `categories`, an object mapping each category name to `Item[]` |
| `OpenStatus` | `restaurantId, at, open` |
| `Owner` | `restaurantId, name` |
| `Error` | `detail` |

Ordering's `Restaurant`, `Menu` and `Item` shapes reuse these fields. Ordering adds `deliveryFee` itself and ignores `category` inside a menu.

## Calls made to Catalog

Catalog calls no other service. These are the calls it answers for Ordering's `CatalogGateway` (8002). The console client calls only the owner routes and the menu.

| Caller | HTTP request | Used for |
| --- | --- | --- |
| `CatalogGateway.restaurants` | GET `/restaurants?cuisine=…&district=…` | Restaurant list with fees for the customer (F-3, F-4) |
| `CatalogGateway.menu` | GET `/restaurants/{id}/menu` | Menu with fees, add to cart, cart refresh and placement (F-5, F-6, F-18) |
| `CatalogGateway.is_open` | GET `/restaurants/{id}/open?at=…` | Opening check on add and placement (F-20) |
| Console client | POST `/owners/login`, POST `/restaurants/{id}/menu`, PATCH `/restaurants/{id}/menu/{itemId}`, GET `/restaurants/{id}/menu` | Owner login and menu management (F-16, F-17) |

**Clock.** `main.py` injects a clock starting at `FOODFLOW_TIME` or system time. Catalog and Ordering start from the same value, so a listing and Ordering's later `open?at=` check agree.

**Persistence (BR-18).** Catalog uses parameterised `sqlite3` queries on its own database file. On first start, when the database holds no restaurants, it seeds restaurants, opening hours, minimum baskets, PINs and menus from `restaurants.json` and ignores the old `deliveryFee`. On restart it restores its own data, including menu edits. Each request loads the restaurant again, and `SqliteRestaurantRepository.save` writes the restaurant and its menu in one transaction, so a failed save leaves nothing half-written. A missing or damaged file or database stops startup with a clear error.

**OpenAPI.** The API implementation in [#188](https://github.com/oop-group4-marmara/CSE3063F26-foodflow-team4/issues/188) exports FastAPI's `/openapi.json` as `docs/api/catalog.openapi.json`.
