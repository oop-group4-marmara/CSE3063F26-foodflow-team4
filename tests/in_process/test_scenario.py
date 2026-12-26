"""Iteration 3 demo steps 3–5 with real domain controllers in one process."""

import json
from calendar import Day
from datetime import datetime, time
from decimal import Decimal
from importlib.util import find_spec
from pathlib import Path

import pytest

DEMO_TIME = datetime(2026, 11, 20, 21, 30)
DATA = Path(__file__).resolve().parents[2] / "data"


class FixedClock:
    def now(self) -> datetime:
        return DEMO_TIME


def _seed(name: str) -> dict:
    return json.loads((DATA / name).read_text(encoding="utf-8"), parse_float=Decimal)


def _restaurant():
    from foodflow_catalog.domain.menu_item import MenuItem
    from foodflow_catalog.domain.money import Money
    from foodflow_catalog.domain.opening_hours import OpeningHours, TimeRange
    from foodflow_catalog.domain.restaurant import Restaurant

    row = next(r for r in _seed("restaurants.json")["restaurants"] if r["id"] == "R01")
    schedule = {}
    for day, interval in row["openingHours"].items():
        start, end = interval.split("-")
        schedule[Day[day]] = TimeRange(
            time.fromisoformat(start), time.fromisoformat(end)
        )
    return Restaurant(
        restaurant_id=row["id"],
        name=row["name"],
        cuisine=row["cuisine"],
        district=row["district"],
        minimum_basket=Money(row["minimumBasket"]),
        owner_pin=row["ownerPin"],
        opening_hours=OpeningHours(schedule),
        menu=[
            MenuItem(
                item_id=item["id"],
                name=item["name"],
                category=item["category"],
                price=Money(item["price"]),
                available=item["available"],
            )
            for item in row["menu"]
        ],
    )


def _districts():
    from foodflow_delivery.domain.district_map import DistrictMap
    from foodflow_ordering.domain.district import District

    from .memory_repositories import MemoryDeliveryDistricts, MemoryDistricts

    data = _seed("districts.json")
    same = data["sameDistrictKm"]
    by_origin = {name: {} for name in data["districts"]}
    pairs = {}
    for row in data["distances"]:
        a, b, km = row["a"], row["b"], row["km"]
        by_origin[a][b] = by_origin[b][a] = km
        pairs[frozenset((a, b))] = km

    ordering = MemoryDistricts(
        {name: District(name, distances, same) for name, distances in by_origin.items()}
    )
    delivery = MemoryDeliveryDistricts(DistrictMap(pairs, same))
    return ordering, delivery.load_map()


def _delivery_store():
    from foodflow_delivery.domain.courier import Courier

    from .memory_repositories import DeliveryStore

    store = DeliveryStore()
    # Seed C06 first so taking the first available courier fails the tie-break.
    couriers = {c["id"]: c for c in _seed("couriers.json")["couriers"]}
    for courier_id in ("C06", "C01"):
        row = couriers[courier_id]
        store.couriers.add(
            Courier(
                courier_id=courier_id,
                name=row["name"],
                pin=row["pin"],
                district=row["district"],
                online=False,
                current_order_id=None,
            )
        )
    return store


@pytest.fixture
def services():
    # Skip only absent modules on the skeleton. Errors inside them must still fail.
    ports = {
        178: "foodflow_ordering.domain.gateways",
        179: "foodflow_catalog.domain.catalog",
        180: "foodflow_ordering.domain.shopping",
        181: "foodflow_ordering.domain.order_actions",
        182: "foodflow_delivery.domain.delivery_desk",
    }
    missing = [
        f"#{issue}" for issue, module in ports.items() if find_spec(module) is None
    ]
    if missing:
        pytest.skip("Waiting for domain ports " + ", ".join(missing))

    from foodflow_catalog.domain.catalog import Catalog
    from foodflow_delivery.domain.delivery_desk import DeliveryDesk
    from foodflow_delivery.domain.dispatcher import Dispatcher
    from foodflow_ordering.domain.order_actions import OrderActions
    from foodflow_ordering.domain.shopping import Shopping

    from .adapters import InProcessCatalog, InProcessDelivery, InProcessOrdering
    from .memory_repositories import MemoryCustomers, MemoryOrders, MemoryRestaurants

    clock = FixedClock()
    restaurants = MemoryRestaurants()
    restaurants.save(_restaurant())
    catalog = Catalog(restaurants, clock)

    districts, delivery_map = _districts()
    store = _delivery_store()
    customers = MemoryCustomers()
    orders = MemoryOrders(customers)
    shopping = Shopping(customers, orders, districts, InProcessCatalog(catalog), clock)
    actions = OrderActions(customers, orders, InProcessDelivery(lambda: desk), clock)
    desk = DeliveryDesk(
        store.unit_of_work,
        InProcessOrdering(actions),
        Dispatcher(delivery_map),
        delivery_map,
        clock,
    )
    return catalog, shopping, actions, desk


def test_demo_scenario(services) -> None:
    from foodflow_catalog.domain.money import Money as CatalogMoney
    from foodflow_delivery.domain.errors import Conflict as DeliveryConflict
    from foodflow_delivery.domain.job import JobStatus
    from foodflow_delivery.domain.order_info import OrderStatus as DeliveryOrderStatus
    from foodflow_ordering.domain.customer import Address
    from foodflow_ordering.domain.errors import Conflict
    from foodflow_ordering.domain.money import Money
    from foodflow_ordering.domain.order_status import OrderStatus

    catalog, shopping, actions, desk = services

    # Step 3. The seed has R01-01 disabled, so the owner also puts it back on sale.
    owner = catalog.login("R01", "1971").restaurant_id
    assert owner == "R01"
    before, _ = catalog.menu("R01")
    assert before.item("R01-01").price.amount == Decimal("140.00")
    assert before.item("R01-04").available
    catalog.change_item(
        "R01", owner, "R01-01", price=CatalogMoney(Decimal("150.00")), available=True
    )
    catalog.change_item("R01", owner, "R01-04", price=None, available=False)
    for courier_id, pin in (("C06", "6655"), ("C01", "3217")):
        courier = desk.login(courier_id, pin)
        courier = desk.go_online(courier.courier_id)
        assert courier.is_available and courier.district == "Kadıköy"

    # Step 4. The subtotal alone must meet the minimum, even if the fee covers the gap.
    address = Address("Kadıköy", "Moda Cad. 1")
    customer = shopping.register("Ada", "ada@example.com", address)
    customer_id = customer.customer_id
    assert customer_id is not None
    [(listing, fee)] = shopping.restaurants(customer_id, "Turkish", "Kadıköy")
    assert listing.restaurant.restaurant_id == "R01"
    assert listing.open
    assert listing.minimum_basket == Money(Decimal("150.00"))
    assert fee == Money(Decimal("29.00"))
    menu, _ = shopping.menu(customer_id, "R01")
    assert menu.require_item("R01-01").price == Money(Decimal("150.00"))
    assert not menu.require_item("R01-04").available

    cart, fee = shopping.add_item(customer_id, "R01", "R01-06", 3)
    assert cart.subtotal() == Money(Decimal("135.00"))
    assert cart.total(fee) == Money(Decimal("164.00"))
    with pytest.raises(Conflict):
        shopping.add_item(customer_id, "R01", "R01-04", 1)
    unchanged, _ = shopping.cart(customer_id)
    [drink] = unchanged.lines
    assert drink.item.item_id == "R01-06" and drink.quantity == 3
    with pytest.raises(Conflict):
        shopping.place_order(customer_id)
    assert actions.history(customer_id) == []
    cart, _ = shopping.cart(customer_id)
    assert cart.subtotal() == Money(Decimal("135.00"))

    shopping.remove_item(customer_id, "R01-06")
    shopping.add_item(customer_id, "R01", "R01-01", 1)
    receipt = shopping.place_order(customer_id)
    order_id = receipt.order_id
    assert order_id is not None
    assert receipt.status is OrderStatus.PLACED
    assert receipt.placed_at == DEMO_TIME
    [line] = receipt.lines
    assert line.item_id == "R01-01" and line.quantity == 1
    assert line.unit_price == Money(Decimal("150.00"))
    assert receipt.subtotal() == listing.minimum_basket
    assert receipt.delivery_fee == Money(Decimal("29.00"))
    assert receipt.total() == Money(Decimal("179.00"))
    assert not shopping.cart(customer_id)[0].lines

    # Step 5. Both couriers are equally close. Only C01 may collect the ready order.
    accepted = actions.accept(order_id, owner, 20)
    assert accepted.order.status is OrderStatus.ACCEPTED
    assert accepted.order.prep_minutes == 20
    assert accepted.order.accepted_at == DEMO_TIME
    assert accepted.courier_id == "C01"
    ready = actions.ready(order_id, owner)
    assert ready.status is OrderStatus.READY
    with pytest.raises(DeliveryConflict):
        desk.pick_up("C06", order_id)
    assert desk.current_job("C06") is None
    current = desk.current_job("C01")
    assert current is not None
    assert current.job.order_id == order_id
    assert current.job.status is JobStatus.ASSIGNED
    assert current.job.assigned_at == DEMO_TIME
    assert current.order.order_status is DeliveryOrderStatus.READY
    assert current.order.restaurant_id == "R01"
    assert current.order.delivery_district == address.district
    assert current.order.delivery_street == address.street

    picked_up = desk.pick_up("C01", order_id)
    assert picked_up.status is JobStatus.PICKED_UP
    assert actions.job(order_id).status is OrderStatus.PICKED_UP
    delivered = desk.deliver("C01", order_id)
    assert delivered.status is JobStatus.DELIVERED
    assert desk.current_job("C01") is None
    assert desk.login("C01", "3217").is_available
    [completed] = actions.history(customer_id)
    assert completed.order.status is OrderStatus.DELIVERED
    assert completed.courier_id == "C01"
