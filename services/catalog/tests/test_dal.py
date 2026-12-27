import json
import sqlite3
from calendar import Day
from contextlib import closing
from datetime import time
from decimal import Decimal
from pathlib import Path

import pytest

import foodflow_catalog
from foodflow_catalog.dal.restaurant_repository import SqliteRestaurantRepository
from foodflow_catalog.domain.catalog import Catalog
from foodflow_catalog.domain.clock import Clock
from foodflow_catalog.domain.errors import NotFound
from foodflow_catalog.domain.menu_item import MenuItem
from foodflow_catalog.domain.money import Money
from foodflow_catalog.domain.opening_hours import OpeningHours, TimeRange

SEED = Path(foodflow_catalog.__file__).parent / "data" / "restaurants.json"


def money(amount: str) -> Money:
    return Money(Decimal(amount))


@pytest.fixture
def database(tmp_path: Path) -> Path:
    path = tmp_path / "catalog.db"
    start(path)
    return path


def start(database: Path, seed: Path = SEED) -> None:
    with closing(sqlite3.connect(database)) as db:
        SqliteRestaurantRepository(db).seed(seed)


def change(database: Path, sql: str) -> None:
    with closing(sqlite3.connect(database)) as db, db:
        db.execute(sql)


def test_first_start_loads_the_file(database: Path) -> None:
    with closing(sqlite3.connect(database)) as db:
        restaurants = SqliteRestaurantRepository(db).all()
    assert [r.restaurant_id for r in restaurants] == ["R01", "R02", "R03", "R04", "R05", "R06"]
    kebapci = restaurants[0]
    assert (kebapci.name, kebapci.cuisine, kebapci.district) == (
        "Kebapçı Mehmet",
        "Turkish",
        "Kadıköy",
    )
    assert kebapci.minimum_basket == money("150")
    assert kebapci.check_pin("1971")
    assert len(kebapci.opening_hours.schedule) == 7
    assert kebapci.opening_hours.schedule[Day.FRIDAY] == TimeRange(time(11, 30), time(0, 30))
    assert [item.item_id for item in kebapci.menu] == [f"R01-0{n}" for n in range(1, 8)]
    assert kebapci.menu[0] == MenuItem("R01-01", "Lahmacun", "Main", money("140"), False)


def test_a_saved_restaurant_is_the_same_after_a_restart(database: Path) -> None:
    with closing(sqlite3.connect(database)) as db:
        repository = SqliteRestaurantRepository(db)
        saved = repository.get("R01")
        saved.name = "Kebapçı Şükrü"
        saved.cuisine = "Kebap"
        saved.district = "Beşiktaş"
        saved.owner_pin = "0042"
        saved.minimum_basket = money("175.50")
        saved.opening_hours = OpeningHours({Day.SUNDAY: TimeRange(time(9), time(1, 15))})
        saved.menu.reverse()
        saved.item("R01-02").change_price(money("333.33"))
        saved.item("R01-03").set_available(False)
        saved.add_item("Baklava", "Dessert", money("0.10"))
        repository.save(saved)
        others = repository.all()[1:]
    start(database)
    with closing(sqlite3.connect(database)) as db:
        assert SqliteRestaurantRepository(db).all() == [saved, *others]


def test_menu_edits_survive_a_restart(database: Path, fixed_clock: Clock) -> None:
    with closing(sqlite3.connect(database)) as db:
        catalog = Catalog(SqliteRestaurantRepository(db), fixed_clock)
        item = catalog.add_item("R01", "R01", "Baklava", "Dessert", money("150"))
        catalog.change_item("R01", "R01", "R01-01", money("145"), True)
    start(database)
    with closing(sqlite3.connect(database)) as db:
        restaurant = SqliteRestaurantRepository(db).get("R01")
    assert item.item_id == "R01-08"
    assert restaurant.menu[-1] == item
    assert restaurant.item("R01-01") == MenuItem("R01-01", "Lahmacun", "Main", money("145"), True)


def test_an_unknown_restaurant_is_not_found(database: Path) -> None:
    with closing(sqlite3.connect(database)) as db, pytest.raises(NotFound):
        SqliteRestaurantRepository(db).get("R99' OR '1'='1")


def test_a_failed_save_changes_nothing(database: Path) -> None:
    with closing(sqlite3.connect(database)) as db:
        repository = SqliteRestaurantRepository(db)
        before = repository.all()
        restaurant = repository.get("R01")
        restaurant.name = "Changed"
        restaurant.item("R01-02").change_price(money("1"))
        restaurant.menu.append(MenuItem("R02-01", "Taken ID", "Main", money("1")))
        with pytest.raises(sqlite3.IntegrityError):
            repository.save(restaurant)
        assert repository.all() == before


def test_a_later_start_does_not_need_the_file(database: Path, tmp_path: Path) -> None:
    start(database, tmp_path / "missing.json")


def test_a_missing_file_stops_startup(tmp_path: Path) -> None:
    database = tmp_path / "catalog.db"
    with pytest.raises(RuntimeError, match=r"Could not read .*missing\.json"):
        start(database, tmp_path / "missing.json")
    start(database)


@pytest.mark.parametrize(
    ("change_seed", "reason"),
    [
        (lambda rows: rows.clear(), "restaurants must not be empty"),
        (lambda rows: rows.append(rows[0]), "Restaurant IDs must be unique"),
        (lambda rows: rows.append("R07"), "id is missing"),
        (lambda rows: rows[5].pop("ownerPin"), "ownerPin is missing"),
        (lambda rows: rows[5].update(name=" "), "name must not be blank"),
        (lambda rows: rows[5].update(minimumBasket="150"), "minimumBasket is missing"),
        (lambda rows: rows[5].update(minimumBasket=-1), "non-negative"),
        (lambda rows: rows[5]["openingHours"].update(MONDAY="09:30"), "openingHours MONDAY"),
        (lambda rows: rows[5]["openingHours"].update(MONDAY="09:30-25:00"), "openingHours MONDAY"),
        (lambda rows: rows[5]["openingHours"].update(FUNDAY="09:30-10:00"), "openingHours FUNDAY"),
        (lambda rows: rows[5]["menu"][0].update(price=0), "Price must be positive"),
        (lambda rows: rows[5]["menu"][0].update(price=float("nan")), "price is missing"),
        (lambda rows: rows[5]["menu"][0].update(available="false"), "available is missing"),
    ],
)
def test_invalid_file_data_stops_startup(tmp_path: Path, change_seed, reason: str) -> None:
    data = json.loads(SEED.read_text(encoding="utf-8"))
    change_seed(data["restaurants"])
    seed = tmp_path / "restaurants.json"
    seed.write_text(json.dumps(data), encoding="utf-8")
    database = tmp_path / "catalog.db"
    with pytest.raises(RuntimeError, match=f"Invalid data in .*{reason}"):
        start(database, seed)
    with closing(sqlite3.connect(database)) as db:
        assert SqliteRestaurantRepository(db).all() == []


@pytest.mark.parametrize("content", [b"", b"{", b"[]", b"\xff", b"1e99999999999999999999"])
def test_a_malformed_file_stops_startup(tmp_path: Path, content: bytes) -> None:
    seed = tmp_path / "restaurants.json"
    seed.write_bytes(content)
    with pytest.raises(RuntimeError, match="Invalid data in"):
        start(tmp_path / "catalog.db", seed)


def test_a_repeated_item_id_leaves_no_partial_data(tmp_path: Path) -> None:
    data = json.loads(SEED.read_text(encoding="utf-8"))
    data["restaurants"][5]["menu"][0]["id"] = "R01-01"
    seed = tmp_path / "restaurants.json"
    seed.write_text(json.dumps(data), encoding="utf-8")
    database = tmp_path / "catalog.db"
    with pytest.raises(RuntimeError, match="menu_items.id"):
        start(database, seed)
    with closing(sqlite3.connect(database)) as db:
        assert SqliteRestaurantRepository(db).all() == []


@pytest.mark.parametrize(
    ("sql", "reason"),
    [
        ("DROP TABLE menu_items", "missing table menu_items"),
        ("DELETE FROM restaurants WHERE id = 'R01'", "broken foreign key"),
        ("UPDATE restaurants SET minimum_basket = 'much' WHERE id = 'R02'", "restaurant R02"),
        ("UPDATE restaurants SET owner_pin = '' WHERE id = 'R02'", "restaurant R02"),
        ("UPDATE opening_hours SET end_time = 'late' WHERE day = 0", "restaurant R01"),
        ("UPDATE menu_items SET price = '-1' WHERE id = 'R02-01'", "restaurant R02"),
    ],
)
def test_damaged_state_stops_startup(database: Path, sql: str, reason: str) -> None:
    change(database, sql)
    with pytest.raises(RuntimeError, match=f"The Catalog database is damaged: .*{reason}"):
        start(database)


def test_an_invalid_availability_stops_startup(database: Path) -> None:
    with closing(sqlite3.connect(database)) as db, db:
        db.execute("PRAGMA ignore_check_constraints = ON")
        db.execute("UPDATE menu_items SET available = 7 WHERE id = 'R02-01'")
    with pytest.raises(RuntimeError, match="integrity check failed"):
        start(database)


def test_text_that_cannot_be_stored_stops_startup(tmp_path: Path) -> None:
    data = json.loads(SEED.read_text(encoding="utf-8"))
    data["restaurants"][5]["name"] = "\ud800"
    seed = tmp_path / "restaurants.json"
    seed.write_text(json.dumps(data), encoding="utf-8")
    database = tmp_path / "catalog.db"
    with pytest.raises(RuntimeError, match="Could not prepare the Catalog database"):
        start(database, seed)
    with closing(sqlite3.connect(database)) as db:
        assert SqliteRestaurantRepository(db).all() == []


def test_a_file_that_is_not_a_database_stops_startup(tmp_path: Path) -> None:
    database = tmp_path / "catalog.db"
    database.write_text("not a database" * 100)
    with pytest.raises(RuntimeError, match="Could not prepare the Catalog database"):
        start(database)
