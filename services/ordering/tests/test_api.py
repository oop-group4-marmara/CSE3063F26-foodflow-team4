import json
import logging
import os
import subprocess
import sys
from collections.abc import Iterator
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from functools import partial
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

import foodflow_ordering
from foodflow_ordering.api.app import create_app
from foodflow_ordering.api.controllers import Controllers
from foodflow_ordering.dal.unit_of_work import SqliteUnitOfWork
from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.clock import Clock
from foodflow_ordering.domain.money import Money

from .fakes import FakeCatalogGateway, FakeDeliveryGateway

PACKAGE = Path(foodflow_ordering.__file__).parent
ROOT = Path(__file__).parents[3]
NOW = "2026-11-20T21:30:00"
OWNER = {"X-Restaurant-Id": "R01"}
OTHER_OWNER = {"X-Restaurant-Id": "R02"}
ADA = {
    "name": "Ada",
    "email": "Ada@Example.com",
    "address": {"district": "Kadıköy", "street": "Moda Cad. 1"},
}
RESTAURANT = {"restaurantId": "R01", "name": "Kebapçı Mehmet", "district": "Kadıköy"}
ADANA = {
    "itemId": "R01-01",
    "itemName": "Adana",
    "unitPrice": "150.00",
    "quantity": 1,
    "lineTotal": "150.00",
}
EMPTY_CART = {
    "restaurantId": None,
    "lines": [],
    "subtotal": "0.00",
    "deliveryFee": "0.00",
    "total": "0.00",
}


def money(amount: str) -> Money:
    return Money(Decimal(amount))


def menu(id: str, name: str, *, is_open: bool = True) -> Menu:
    return Menu(
        Listing(RestaurantRef(id, name, "Kadıköy"), "Turkish", is_open, money("150")),
        {
            "Main": [Item(f"{id}-01", "Adana", money("150"), True)],
            "Drink": [
                Item(f"{id}-04", "Şalgam", money("45"), False),
                Item(f"{id}-05", "Ayran", money("40"), True),
            ],
        },
    )


@pytest.fixture
def catalog() -> FakeCatalogGateway:
    return FakeCatalogGateway(
        {
            "R01": menu("R01", "Kebapçı Mehmet"),
            "R02": menu("R02", "Köfteci"),
            "R03": menu("R03", "Gece", is_open=False),
        }
    )


@pytest.fixture
def delivery() -> FakeDeliveryGateway:
    return FakeDeliveryGateway("C01")


@pytest.fixture
def client(
    tmp_path: Path,
    fixed_clock: Clock,
    catalog: FakeCatalogGateway,
    delivery: FakeDeliveryGateway,
) -> Iterator[TestClient]:
    database = tmp_path / "ordering.db"
    SqliteUnitOfWork(database).create_schema()
    with SqliteUnitOfWork(database) as uow:
        uow.districts.seed(PACKAGE / "data" / "districts.json")
        uow.commit()
    controllers = Controllers(
        partial(SqliteUnitOfWork, database), catalog, delivery, fixed_clock
    )
    app = create_app(controllers, logging.getLogger("test_ordering"))
    with TestClient(app, raise_server_exceptions=False) as client:
        yield client


@pytest.fixture
def ada(client: TestClient) -> str:
    """Register Ada and return the path of her resources."""
    return f"/customers/{client.post('/customers', json=ADA).json()['customerId']}"


def add(client: TestClient, customer: str, item_id: str = "R01-01", quantity: object = 1):
    body = {"restaurantId": item_id[:3], "itemId": item_id, "quantity": quantity}
    return client.post(f"{customer}/cart/items", json=body)


@pytest.fixture
def order(client: TestClient, ada: str) -> str:
    """Place an order for Ada and return its path."""
    assert add(client, ada).status_code == 200
    return f"/orders/{client.post(f'{ada}/orders').json()['orderId']}"


def accept(client: TestClient, order: str, minutes: object = 20):
    return client.post(f"{order}/accept", json={"prepMinutes": minutes}, headers=OWNER)


def refusal(response) -> tuple[int, str]:
    assert list(response.json()) == ["detail"]
    return response.status_code, response.json()["detail"]


def test_registers_and_logs_in(client: TestClient) -> None:
    customer = {**ADA, "customerId": 1, "email": "ada@example.com"}
    registered = client.post("/customers", json=ADA)
    assert (registered.status_code, registered.json()) == (201, customer)
    logged_in = client.post("/customers/login", json={"email": " ADA@example.com "})
    assert (logged_in.status_code, logged_in.json()) == (200, customer)

    assert refusal(client.post("/customers", json=ADA)) == (
        409,
        "This e-mail is already registered. Log in instead.",
    )
    unknown = client.post("/customers/login", json={"email": "b@example.com"})
    assert refusal(unknown) == (404, "Customer not found.")
    assert client.post("/customers/login", json={"email": "b"}).status_code == 400


@pytest.mark.parametrize(
    ("change", "detail"),
    [
        ({"name": "4"}, "Enter a name of 2 to 50 letters"),
        ({"email": "ada"}, "Enter an e-mail address"),
        ({"address": {"district": "Kadıköy", "street": " "}}, "Enter a street."),
        ({"address": {"district": "Ankara", "street": "1"}}, "Unknown district"),
        ({"address": {"district": "Kadıköy"}}, "street is required."),
        ({"address": None}, "address: "),
    ],
)
def test_refuses_an_invalid_registration(
    client: TestClient, change: dict, detail: str
) -> None:
    status, message = refusal(client.post("/customers", json={**ADA, **change}))
    assert status == 400
    assert message.startswith(detail)


@pytest.mark.parametrize(
    ("body", "detail"),
    [
        (b"{", "The request body is not valid JSON."),
        (b"[]", "The request body must be a JSON object."),
        (b"", "The request body must be a JSON object."),
        (b"{}", "email is required."),
    ],
)
def test_answers_400_for_an_unreadable_body(
    client: TestClient, body: bytes, detail: str
) -> None:
    headers = {"Content-Type": "application/json"}
    response = client.post("/customers/login", content=body, headers=headers)
    assert refusal(response) == (400, detail)


@pytest.mark.parametrize("number", ["0", "-1", "abc", "+1", "1_0", "1.0", str(2**63)])
def test_answers_400_for_a_bad_number(client: TestClient, number: str) -> None:
    for path in ("restaurants", "restaurants/R01/menu", "cart", "orders"):
        assert client.get(f"/customers/{number}/{path}").status_code == 400
    assert client.get(f"/orders/{number}/job").status_code == 400
    assert client.post(f"/orders/{number}/picked-up").status_code == 400


def test_lists_restaurants_with_fees(client: TestClient, ada: str) -> None:
    response = client.get(f"{ada}/restaurants")
    assert response.status_code == 200
    assert response.json()[0] == {
        **RESTAURANT,
        "cuisine": "Turkish",
        "open": True,
        "minimumBasket": "150.00",
        "deliveryFee": "29.00",
    }
    assert [row["open"] for row in response.json()] == [True, True, False]
    filters = {"cuisine": "thai", "district": ""}
    assert client.get(f"{ada}/restaurants", params=filters).json() == []


def test_shows_a_menu_by_category(client: TestClient, ada: str) -> None:
    body = client.get(f"{ada}/restaurants/R01/menu").json()
    assert body["restaurant"]["deliveryFee"] == "29.00"
    assert list(body["categories"]) == ["Main", "Drink"]
    assert body["categories"]["Drink"][0] == {
        "itemId": "R01-04",
        "name": "Şalgam",
        "price": "45.00",
        "available": False,
    }
    missing = client.get(f"{ada}/restaurants/R99/menu")
    assert refusal(missing) == (404, "Restaurant not found.")
    assert client.get(f"{ada}/restaurants/X/menu").status_code == 400


def test_edits_a_cart(client: TestClient, ada: str) -> None:
    assert client.get(f"{ada}/cart").json() == EMPTY_CART
    added = add(client, ada)
    assert added.json() == {
        "restaurantId": "R01",
        "lines": [{**ADANA, "available": True}],
        "subtotal": "150.00",
        "deliveryFee": "29.00",
        "total": "179.00",
    }
    assert client.get(f"{ada}/cart").json() == added.json()

    changed = client.patch(f"{ada}/cart/items/R01-01", json={"quantity": 3})
    assert (changed.status_code, changed.content) == (204, b"")
    assert client.get(f"{ada}/cart").json()["subtotal"] == "450.00"
    assert client.delete(f"{ada}/cart/items/R01-01").status_code == 204
    assert client.get(f"{ada}/cart").json() == EMPTY_CART
    missing = client.delete(f"{ada}/cart/items/R01-01")
    assert refusal(missing) == (404, "Cart item not found.")

    add(client, ada)
    assert client.delete(f"{ada}/cart").status_code == 204
    assert client.get(f"{ada}/cart").json() == EMPTY_CART


@pytest.mark.parametrize(
    ("item_id", "quantity", "status"),
    [
        ("R01-01", 0, 400),
        ("R01-01", 20, 400),  # 21 with the item that is already in the cart
        ("R01-01", "2", 400),
        ("R01-01", True, 400),
        ("adana", 1, 400),
        ("R01-99", 1, 404),
        ("R99-01", 1, 404),
        ("R01-04", 1, 409),
        ("R02-01", 1, 409),
        ("R03-01", 1, 409),
    ],
)
def test_refuses_an_item_and_keeps_the_cart(
    client: TestClient, ada: str, item_id: str, quantity: object, status: int
) -> None:
    before = add(client, ada).json()
    assert refusal(add(client, ada, item_id, quantity))[0] == status
    assert client.get(f"{ada}/cart").json() == before


def test_places_an_order_and_clears_the_cart(client: TestClient, ada: str) -> None:
    add(client, ada)
    response = client.post(f"{ada}/orders")
    receipt = {
        "orderId": 1,
        "status": "PLACED",
        "restaurant": RESTAURANT,
        "deliveryAddress": ADA["address"],
        "lines": [ADANA],
        "subtotal": "150.00",
        "deliveryFee": "29.00",
        "total": "179.00",
        "placedAt": NOW,
        "paymentMethod": "CASH_ON_DELIVERY",
    }
    assert (response.status_code, response.json()) == (201, receipt)
    assert client.get(f"{ada}/cart").json() == EMPTY_CART
    details = dict.fromkeys(("prepMinutes", "acceptedAt", "reason", "courierId"))
    assert client.get(f"{ada}/orders").json() == [{**receipt, **details}]


def test_refuses_an_empty_or_small_basket(client: TestClient, ada: str) -> None:
    empty = client.post(f"{ada}/orders")
    assert refusal(empty) == (409, "Add an item to the cart first.")
    cart = add(client, ada, "R01-05", 3).json()
    small = client.post(f"{ada}/orders")
    assert refusal(small) == (
        409,
        "The minimum basket is 150.00 TL before the delivery fee.",
    )
    assert client.get(f"{ada}/cart").json() == cart
    assert client.get(f"{ada}/orders").json() == []


def test_orders_a_cart_only_once(client: TestClient, ada: str) -> None:
    add(client, ada)
    with ThreadPoolExecutor(8) as pool:
        replies = list(pool.map(lambda _: client.post(f"{ada}/orders"), range(8)))
    assert sorted(reply.status_code for reply in replies) == [201] + [409] * 7
    assert len(client.get(f"{ada}/orders").json()) == 1


def test_registers_an_email_only_once(client: TestClient) -> None:
    with ThreadPoolExecutor(8) as pool:
        replies = list(pool.map(lambda _: client.post("/customers", json=ADA), range(8)))
    assert sorted(reply.status_code for reply in replies) == [201] + [409] * 7


def test_catalog_outage_keeps_the_cart(
    client: TestClient, ada: str, catalog: FakeCatalogGateway
) -> None:
    before = add(client, ada).json()
    catalog.down = True
    unavailable = (503, "Catalog is unavailable.")
    assert refusal(client.get(f"{ada}/restaurants")) == unavailable
    assert refusal(client.get(f"{ada}/cart")) == unavailable
    assert refusal(add(client, ada)) == unavailable
    assert refusal(client.post(f"{ada}/orders")) == unavailable
    changed = client.patch(f"{ada}/cart/items/R01-01", json={"quantity": 1})
    assert changed.status_code == 204
    catalog.down = False
    assert client.get(f"{ada}/cart").json() == before
    assert client.get(f"{ada}/orders").json() == []


def test_follows_an_order_to_delivery(client: TestClient, ada: str, order: str) -> None:
    assert accept(client, order).json() == {
        "orderId": 1,
        "status": "ACCEPTED",
        "prepMinutes": 20,
        "acceptedAt": NOW,
        "courierId": "C01",
    }
    ready = client.post(f"{order}/ready", headers=OWNER)
    assert ready.json() == {"orderId": 1, "status": "READY"}
    assert client.get(f"{order}/job").json() == {
        "orderId": 1,
        "status": "READY",
        "restaurant": RESTAURANT,
        "deliveryAddress": ADA["address"],
    }
    picked_up = client.post(f"{order}/picked-up")
    assert picked_up.json() == {"orderId": 1, "status": "PICKED_UP"}
    assert client.post(f"{order}/delivered").json() == {
        "orderId": 1,
        "status": "DELIVERED",
        "deliveryDistrict": "Kadıköy",
    }
    assert refusal(client.post(f"{order}/delivered"))[0] == 409
    [view] = client.get(f"{ada}/orders").json()
    assert (view["status"], view["courierId"]) == ("DELIVERED", "C01")


def test_rejects_with_a_reason(client: TestClient, ada: str, order: str) -> None:
    blank = client.post(f"{order}/reject", json={"reason": " "}, headers=OWNER)
    assert refusal(blank) == (400, "Enter a rejection reason.")
    rejected = client.post(f"{order}/reject", json={"reason": "Closed"}, headers=OWNER)
    assert rejected.json() == {"orderId": 1, "status": "REJECTED"}
    assert client.get(f"{ada}/orders").json()[0]["reason"] == "Closed"
    assert refusal(accept(client, order))[0] == 409


def test_cancels_only_an_own_placed_order(client: TestClient, order: str) -> None:
    url = f"{order}/cancel"
    other = client.post(url, json={"customerId": 2})
    assert refusal(other) == (404, "Order not found.")
    assert client.post(url, json={"customerId": 1}).json()["status"] == "CANCELLED"
    assert refusal(client.post(url, json={"customerId": 1}))[0] == 409


def test_lists_the_orders_of_the_owner(client: TestClient, order: str) -> None:
    url = "/restaurants/R01/orders"
    assert [o["orderId"] for o in client.get(url, headers=OWNER).json()] == [1]
    placed = client.get(url, headers=OWNER, params={"status": "PLACED"})
    assert len(placed.json()) == 1
    ready = client.get(url, headers=OWNER, params={"status": "READY"})
    assert ready.json() == []
    odd = client.get(url, headers=OWNER, params={"status": "ODD"})
    assert odd.status_code == 400
    other = client.get(url, headers=OTHER_OWNER)
    assert refusal(other) == (404, "Restaurant not found.")


def test_checks_the_owner_header(client: TestClient, order: str) -> None:
    calls = {
        "accept": {"prepMinutes": 20},
        "reject": {"reason": "Closed"},
        "ready": None,
    }
    for action, body in calls.items():
        url = f"{order}/{action}"
        missing = client.post(url, json=body)
        assert refusal(missing) == (400, "X-Restaurant-Id is required.")
        other = client.post(url, json=body, headers=OTHER_OWNER)
        assert refusal(other) == (404, "Order not found.")


@pytest.mark.parametrize("minutes", [4, 91, "20", 20.5, None])
def test_refuses_invalid_minutes(client: TestClient, order: str, minutes: object) -> None:
    assert refusal(accept(client, order, minutes))[0] == 400
    assert client.get(f"{order}/job").json()["status"] == "PLACED"


def test_delivery_outage_leaves_the_order_placed(
    client: TestClient, ada: str, order: str, delivery: FakeDeliveryGateway
) -> None:
    delivery.down = True
    assert refusal(accept(client, order)) == (
        503,
        "Delivery is unavailable. Refresh the order and retry if it is still PLACED.",
    )
    # A placed order needs no courier lookup.
    assert client.get(f"{ada}/orders").json()[0]["status"] == "PLACED"
    delivery.down = False
    assert accept(client, order).status_code == 200
    delivery.down = True
    assert refusal(client.get(f"{ada}/orders")) == (503, "Delivery is unavailable.")


def test_a_cancellation_wins_while_acceptance_waits_for_delivery(
    client: TestClient,
    order: str,
    delivery: FakeDeliveryGateway,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def assign(order_id: int, restaurant_district: str) -> str:
        cancelled = client.post(f"{order}/cancel", json={"customerId": 1})
        assert cancelled.status_code == 200
        return "C01"

    monkeypatch.setattr(delivery, "assign", assign)
    assert refusal(accept(client, order)) == (
        409,
        "Order status changed. Refresh the order.",
    )
    assert client.get(f"{order}/job").json()["status"] == "CANCELLED"


def test_logs_requests_and_refusals_without_customer_data(
    client: TestClient, caplog: pytest.LogCaptureFixture
) -> None:
    with caplog.at_level(logging.INFO, "test_ordering"):
        client.post("/customers", json=ADA)
        client.post("/customers", json=ADA)
        client.get("/customers/1/restaurants/%0A/menu")
        client.get("/nowhere")
    messages = [r.getMessage() for r in caplog.records if r.name == "test_ordering"]
    assert messages == [
        "POST /customers 201",
        "POST /customers 409 This e-mail is already registered. Log in instead.",
        "GET /customers/1/restaurants/%0A/menu 400 restaurantId is not valid.",
        "GET /nowhere 404 Not Found",
    ]


def test_openapi_export_is_current(client: TestClient) -> None:
    exported = json.loads(
        (ROOT / "docs" / "api" / "ordering.openapi.json").read_text(encoding="utf-8")
    )
    assert client.get("/openapi.json").json() == exported


def run_main(directory: Path, script: str) -> subprocess.CompletedProcess[str]:
    (directory / "pyproject.toml").touch()
    return subprocess.run(
        [sys.executable, "-c", script],
        cwd=directory,
        env={
            **os.environ,
            "PYTHONPATH": str(PACKAGE.parent),
            "FOODFLOW_TIME": "2026-11-20T21:30",
        },
        capture_output=True,
        text=True,
        check=False,
    )


def test_starts_from_main_and_keeps_its_data(tmp_path: Path) -> None:
    start = (
        "from fastapi.testclient import TestClient\n"
        "from foodflow_ordering.main import app\n"
        "client = TestClient(app)\n"
    )
    register = f"assert client.post('/customers', json={ADA!r}).status_code == 201\n"
    login = "assert client.post('/customers/login', json={'email': 'ada@example.com'}).is_success"
    for script in (start + register, start + login):
        result = run_main(tmp_path, script)
        assert result.returncode == 0, result.stderr
    log = (tmp_path / "logs" / "ordering.log").read_text(encoding="utf-8")
    assert "POST /customers 201" in log
    assert "POST /customers/login 200" in log


def test_does_not_start_with_damaged_data(tmp_path: Path) -> None:
    database = tmp_path / "data" / "state" / "ordering.db"
    database.parent.mkdir(parents=True)
    database.write_bytes(b"not a database" * 100)
    result = run_main(tmp_path, "import foodflow_ordering.main")
    assert result.returncode == 1
    assert "Ordering did not start. Cannot open the Ordering database" in result.stderr
    log = (tmp_path / "logs" / "ordering.log").read_text(encoding="utf-8")
    assert "Ordering did not start." in log
