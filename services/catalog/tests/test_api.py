import json
import logging
import os
import sqlite3
import subprocess
import sys
from collections.abc import Iterator
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

import foodflow_catalog
from foodflow_catalog.api.app import create_app
from foodflow_catalog.dal.restaurant_repository import SqliteRestaurantRepository
from foodflow_catalog.domain.catalog import Catalog
from foodflow_catalog.domain.clock import Clock

PACKAGE = Path(foodflow_catalog.__file__).parent
OWNER = {"X-Restaurant-Id": "R01"}
LOGIN_REFUSED = {"detail": "Wrong restaurant ID or PIN."}
AYRAN = {
    "itemId": "R01-05",
    "name": "Ayran",
    "category": "Drink",
    "price": "40.00",
    "available": True,
}


@pytest.fixture
def client(tmp_path: Path, fixed_clock: Clock) -> Iterator[TestClient]:
    with closing(sqlite3.connect(tmp_path / "catalog.db", check_same_thread=False)) as db:
        restaurants = SqliteRestaurantRepository(db)
        restaurants.seed(PACKAGE / "data" / "restaurants.json")
        app = create_app(
            Catalog(restaurants, fixed_clock), fixed_clock, logging.getLogger("test_catalog")
        )
        with TestClient(app, raise_server_exceptions=False) as client:
            yield client


def test_lists_restaurants_in_id_order(client: TestClient) -> None:
    response = client.get("/restaurants")
    assert response.status_code == 200
    assert [r["restaurantId"] for r in response.json()] == [f"R0{n}" for n in range(1, 7)]
    assert response.json()[0] == {
        "restaurantId": "R01",
        "name": "Kebapçı Mehmet",
        "district": "Kadıköy",
        "cuisine": "Turkish",
        "open": True,
        "minimumBasket": "150.00",
    }


def test_filters_restaurants(client: TestClient) -> None:
    both = client.get("/restaurants", params={"cuisine": "turk", "district": "KADIKÖY"})
    assert [r["restaurantId"] for r in both.json()] == ["R01"]
    none = client.get("/restaurants", params={"cuisine": "Sushi"})
    assert (none.status_code, none.json()) == (200, [])


def test_shows_the_menu_by_category(client: TestClient) -> None:
    response = client.get("/restaurants/R01/menu")
    assert response.status_code == 200
    menu = response.json()
    assert menu["restaurant"]["restaurantId"] == "R01"
    assert list(menu["categories"]) == ["Main", "Soup", "Drink", "Dessert"]
    assert menu["categories"]["Drink"][0] == AYRAN
    assert menu["categories"]["Main"][0]["available"] is False


@pytest.mark.parametrize(
    ("at", "is_open"),
    [("2026-11-21T00:15", True), ("2026-11-21T00:30", False), ("2026-11-20T21:30:05.25", True)],
)
def test_answers_whether_a_restaurant_is_open(client: TestClient, at: str, is_open: bool) -> None:
    response = client.get("/restaurants/R01/open", params={"at": at})
    assert response.status_code == 200
    assert response.json()["open"] is is_open
    assert response.json()["at"].startswith(at)


def test_uses_the_clock_when_no_time_is_given(client: TestClient) -> None:
    assert client.get("/restaurants/R01/open").json() == {
        "restaurantId": "R01",
        "at": "2026-11-20T21:30:00",
        "open": True,
    }


@pytest.mark.parametrize("at", ["", "now", "1795210200", "2026-11-20", "2026-11-20T21:30Z"])
def test_refuses_an_invalid_time(client: TestClient, at: str) -> None:
    response = client.get("/restaurants/R01/open", params={"at": at})
    assert response.status_code == 400
    assert response.json() == {"detail": "at must be a local date-time such as 2026-11-20T21:30."}


def test_owner_login(client: TestClient) -> None:
    response = client.post("/owners/login", json={"restaurantId": "R01", "pin": "1971"})
    assert (response.status_code, response.json()) == (
        200,
        {"restaurantId": "R01", "name": "Kebapçı Mehmet"},
    )


@pytest.mark.parametrize(("id", "pin"), [("R01", "0000"), ("R99", "1971"), ("", ""), ("R01", " ")])
def test_login_refusals_are_alike(client: TestClient, id: str, pin: str) -> None:
    response = client.post("/owners/login", json={"restaurantId": id, "pin": pin})
    assert (response.status_code, response.json()) == (400, LOGIN_REFUSED)


def test_login_refuses_text_that_is_not_unicode(client: TestClient) -> None:
    body = b'{"restaurantId": "\\ud800", "pin": "1971"}'
    headers = {"Content-Type": "application/json"}
    response = client.post("/owners/login", content=body, headers=headers)
    assert response.status_code == 400
    assert response.json()["detail"].startswith("restaurantId: Input should be a valid string")


def test_owner_adds_an_item(client: TestClient) -> None:
    body = {"name": " Baklava ", "category": "Dessert", "price": "150.5"}
    response = client.post("/restaurants/R01/menu", headers=OWNER, json=body)
    added = {
        "itemId": "R01-08",
        "name": "Baklava",
        "category": "Dessert",
        "price": "150.50",
        "available": True,
    }
    assert (response.status_code, response.json()) == (201, added)
    assert client.get("/restaurants/R01/menu").json()["categories"]["Dessert"][-1] == added


@pytest.mark.parametrize(
    ("change", "expected"),
    [
        ({"price": "45.00"}, {"price": "45.00"}),
        ({"price": 45.1}, {"price": "45.10"}),
        ({"available": False}, {"available": False}),
        ({"available": True}, {}),
        ({"price": "45", "available": False}, {"price": "45.00", "available": False}),
    ],
)
def test_owner_changes_an_item(client: TestClient, change: dict, expected: dict) -> None:
    response = client.patch("/restaurants/R01/menu/R01-05", headers=OWNER, json=change)
    assert (response.status_code, response.json()) == (200, AYRAN | expected)
    menu = client.get("/restaurants/R01/menu").json()
    assert menu["categories"]["Drink"][0] == AYRAN | expected


@pytest.mark.parametrize(
    ("method", "path", "headers", "body", "status", "detail"),
    [
        ("GET", "/restaurants/R99/menu", {}, None, 404, "Restaurant not found."),
        ("GET", "/restaurants/R99/open", {}, None, 404, "Restaurant not found."),
        ("GET", "/restaurants/one/menu", {}, None, 400, "id is not valid."),
        ("POST", "/owners/login", {}, {"restaurantId": "R01"}, 400, "pin is required."),
        ("POST", "/restaurants/R01/menu", {}, {}, 400, "X-Restaurant-Id is required."),
        (
            "POST",
            "/restaurants/R01/menu",
            {"X-Restaurant-Id": "owner"},
            {"name": "A", "category": "B", "price": "1"},
            400,
            "X-Restaurant-Id is not valid.",
        ),
        (
            "POST",
            "/restaurants/R02/menu",
            OWNER,
            {"name": "A", "category": "B", "price": "1"},
            404,
            "Restaurant not found.",
        ),
        (
            "POST",
            "/restaurants/R01/menu",
            OWNER,
            {"name": " ", "category": "B", "price": "1"},
            400,
            "name must not be blank.",
        ),
        ("PATCH", "/restaurants/R01/menu/R01-99", OWNER, {"price": "1"}, 404, "Item not found."),
        ("PATCH", "/restaurants/R01/menu/x", OWNER, {"price": "1"}, 400, "itemId is not valid."),
        (
            "PATCH",
            "/restaurants/R02/menu/R02-01",
            OWNER,
            {"price": "1"},
            404,
            "Restaurant not found.",
        ),
        (
            "PATCH",
            "/restaurants/R01/menu/R01-05",
            OWNER,
            {},
            400,
            "Enter a price or an availability to change.",
        ),
    ],
)
def test_refusals(
    client: TestClient,
    method: str,
    path: str,
    headers: dict,
    body: dict | None,
    status: int,
    detail: str,
) -> None:
    before = client.get("/restaurants/R01/menu").json()
    response = client.request(method, path, headers=headers, json=body)
    assert (response.status_code, response.json()) == (status, {"detail": detail})
    assert client.get("/restaurants/R01/menu").json() == before


@pytest.mark.parametrize(
    "change",
    [
        {"price": "0"},
        {"price": "-1"},
        {"price": "1.005"},
        {"price": "NaN"},
        {"price": "1e30"},
        {"price": "free"},
        {"price": True},
        {"available": "yes"},
    ],
)
def test_refuses_an_invalid_change(client: TestClient, change: dict) -> None:
    response = client.patch("/restaurants/R01/menu/R01-05", headers=OWNER, json=change)
    assert response.status_code == 400
    assert list(response.json()) == ["detail"]
    assert client.get("/restaurants/R01/menu").json()["categories"]["Drink"][0] == AYRAN


@pytest.mark.parametrize("content", [b"", b"{", b"[]", b"\xff"])
def test_refuses_a_malformed_body(client: TestClient, content: bytes) -> None:
    response = client.post("/owners/login", content=content)
    assert response.status_code == 400
    assert isinstance(response.json()["detail"], str)


def test_simultaneous_additions_are_all_kept(client: TestClient) -> None:
    def add(number: int) -> str:
        body = {"name": f"Item {number}", "category": "New", "price": "10"}
        return client.post("/restaurants/R01/menu", headers=OWNER, json=body).json()["itemId"]

    with ThreadPoolExecutor(8) as pool:
        ids = list(pool.map(add, range(40)))
    items = client.get("/restaurants/R01/menu").json()["categories"]["New"]
    assert len(set(ids)) == 40
    assert {item["itemId"] for item in items} == set(ids)


def test_logs_requests_and_refusals_without_the_pin(
    client: TestClient, caplog: pytest.LogCaptureFixture
) -> None:
    with caplog.at_level(logging.INFO, "test_catalog"):
        client.get("/restaurants")
        client.post("/owners/login", json={"restaurantId": "R01", "pin": "8642"})
        client.get("/restaurants/R99%0Afake/menu")
        client.get("/orders")
    records = [(r.levelname, r.getMessage()) for r in caplog.records if r.name == "test_catalog"]
    assert records == [
        ("INFO", "GET /restaurants 200"),
        ("WARNING", "POST /owners/login 400 Wrong restaurant ID or PIN."),
        ("WARNING", "GET /restaurants/R99%0Afake/menu 400 id is not valid."),
        ("WARNING", "GET /orders 404 Not Found"),
    ]


def test_logs_an_unexpected_error(
    client: TestClient, tmp_path: Path, caplog: pytest.LogCaptureFixture
) -> None:
    with closing(sqlite3.connect(tmp_path / "catalog.db")) as db, db:
        db.execute("UPDATE menu_items SET price = 'free' WHERE id = 'R01-05'")
    assert client.get("/restaurants/R01/menu").status_code == 500
    assert "GET /restaurants/R01/menu 500" in caplog.text
    assert "The Catalog database is damaged: invalid restaurant R01." in caplog.text


def test_exported_openapi_lists_the_same_routes_and_replies(client: TestClient) -> None:
    exported = Path(__file__).parents[3] / "docs" / "api" / "catalog.openapi.json"

    def replies(schema: dict) -> dict:
        return {
            (path, method): set(operation["responses"])
            for path, operations in schema["paths"].items()
            for method, operation in operations.items()
        }

    current = client.get("/openapi.json").json()
    assert replies(json.loads(exported.read_text(encoding="utf-8"))) == replies(current)
    assert all("422" not in codes for codes in replies(current).values())


START = """
from fastapi.testclient import TestClient
from foodflow_catalog.main import app
print(TestClient(app).get("/restaurants/R01/menu").status_code)
"""


def start_service(folder: Path, **env: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        [sys.executable, "-W", "ignore", "-c", START],
        cwd=folder,
        env=os.environ | {"PYTHONPATH": str(PACKAGE.parent)} | env,
        capture_output=True,
        text=True,
    )


def test_service_creates_its_database_and_starts_again(tmp_path: Path) -> None:
    for _ in range(2):
        result = start_service(tmp_path)
        assert (result.returncode, result.stdout.strip()) == (0, "200")
    assert (tmp_path / "data" / "state" / "catalog.db").is_file()
    log = (tmp_path / "logs" / "catalog.log").read_text(encoding="utf-8")
    assert log.count("INFO GET /restaurants/R01/menu 200") == 2


def test_service_reports_an_unusable_log_folder_and_stops(tmp_path: Path) -> None:
    (tmp_path / "logs").write_text("not a folder")
    result = start_service(tmp_path)
    assert result.returncode == 1
    assert result.stderr.startswith("Catalog did not start.")
    assert "Traceback" not in result.stderr


def test_service_reports_a_damaged_database_and_stops(tmp_path: Path) -> None:
    database = tmp_path / "data" / "state" / "catalog.db"
    database.parent.mkdir(parents=True)
    database.write_text("not a database" * 100)
    result = start_service(tmp_path)
    assert result.returncode == 1
    assert result.stderr.startswith("Catalog did not start. Could not prepare")
    assert "Traceback" not in result.stderr
    assert "Catalog did not start." in (tmp_path / "logs" / "catalog.log").read_text()
