import json
import sqlite3
from calendar import Day
from datetime import datetime, time
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Any

from ..domain.errors import NotFound
from ..domain.menu_item import MenuItem
from ..domain.money import Money
from ..domain.opening_hours import OpeningHours, TimeRange
from ..domain.repositories import RestaurantRepository
from ..domain.restaurant import Restaurant

SCHEMA = Path(__file__).with_name("schema.sql")
TABLES = {"restaurants", "opening_hours", "menu_items"}
SELECT_RESTAURANTS = (
    "SELECT id, name, cuisine, district, minimum_basket, owner_pin FROM restaurants"
)


class SqliteRestaurantRepository(RestaurantRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db
        self._db.execute("PRAGMA foreign_keys = ON")

    def seed(self, path: Path) -> None:
        """Prepare the database at startup and load the file only if it holds no restaurants."""
        try:
            self._create_or_check_tables()
            if self._db.execute("SELECT 1 FROM restaurants").fetchone() is None:
                restaurants = _read_file(path)
                with self._db:
                    for restaurant in restaurants:
                        self._write(restaurant)
            self.all()
        except (sqlite3.Error, UnicodeError) as error:
            raise RuntimeError(f"Could not prepare the Catalog database: {error}.") from error

    def all(self) -> list[Restaurant]:
        rows = self._db.execute(f"{SELECT_RESTAURANTS} ORDER BY id").fetchall()
        return [self._restaurant(row) for row in rows]

    def get(self, id: str) -> Restaurant:
        row = self._db.execute(f"{SELECT_RESTAURANTS} WHERE id = ?", (id,)).fetchone()
        if row is None:
            raise NotFound("Restaurant")
        return self._restaurant(row)

    def save(self, restaurant: Restaurant) -> None:
        with self._db:
            self._write(restaurant)

    def _create_or_check_tables(self) -> None:
        tables = {
            name
            for (name,) in self._db.execute("SELECT name FROM sqlite_master WHERE type = 'table'")
        }
        if not tables:
            self._db.executescript(f"BEGIN;\n{SCHEMA.read_text(encoding='utf-8')}\nCOMMIT;")
            return
        if missing := TABLES - tables:
            raise _damaged(f"missing table {', '.join(sorted(missing))}")
        if self._db.execute("PRAGMA integrity_check").fetchone() != ("ok",):
            raise _damaged("integrity check failed")
        if (row := self._db.execute("PRAGMA foreign_key_check").fetchone()) is not None:
            raise _damaged(f"broken foreign key in table {row[0]}")

    def _restaurant(self, row: tuple[str, ...]) -> Restaurant:
        id, name, cuisine, district, minimum_basket, owner_pin = row
        hours = self._db.execute(
            "SELECT day, start_time, end_time FROM opening_hours WHERE restaurant_id = ?", (id,)
        ).fetchall()
        items = self._db.execute(
            "SELECT id, name, category, price, available FROM menu_items"
            " WHERE restaurant_id = ? ORDER BY position",
            (id,),
        ).fetchall()
        try:
            return Restaurant(
                restaurant_id=id,
                name=name,
                cuisine=cuisine,
                district=district,
                minimum_basket=Money(Decimal(minimum_basket)),
                owner_pin=owner_pin,
                opening_hours=OpeningHours(
                    {
                        Day(day): TimeRange(time.fromisoformat(start), time.fromisoformat(end))
                        for day, start, end in hours
                    }
                ),
                menu=[
                    MenuItem(item_id, item_name, category, Money(Decimal(price)), bool(available))
                    for item_id, item_name, category, price, available in items
                ],
            )
        except (InvalidOperation, TypeError, ValueError) as error:
            # A ValueError would reach the client as its own mistake.
            raise _damaged(f"invalid restaurant {id}") from error

    def _write(self, restaurant: Restaurant) -> None:
        id = restaurant.restaurant_id
        self._db.execute(
            "INSERT INTO restaurants (id, name, cuisine, district, minimum_basket, owner_pin)"
            " VALUES (?, ?, ?, ?, ?, ?)"
            " ON CONFLICT (id) DO UPDATE SET name = excluded.name, cuisine = excluded.cuisine,"
            " district = excluded.district, minimum_basket = excluded.minimum_basket,"
            " owner_pin = excluded.owner_pin",
            (
                id,
                restaurant.name,
                restaurant.cuisine,
                restaurant.district,
                str(restaurant.minimum_basket.amount),
                restaurant.owner_pin,
            ),
        )
        self._db.execute("DELETE FROM opening_hours WHERE restaurant_id = ?", (id,))
        self._db.executemany(
            "INSERT INTO opening_hours (restaurant_id, day, start_time, end_time)"
            " VALUES (?, ?, ?, ?)",
            [
                (id, int(day), interval.start.isoformat(), interval.end.isoformat())
                for day, interval in restaurant.opening_hours.schedule.items()
            ],
        )
        self._db.execute("DELETE FROM menu_items WHERE restaurant_id = ?", (id,))
        self._db.executemany(
            "INSERT INTO menu_items (id, restaurant_id, position, name, category, price, available)"
            " VALUES (?, ?, ?, ?, ?, ?, ?)",
            [
                (
                    item.item_id,
                    id,
                    position,
                    item.name,
                    item.category,
                    str(item.price.amount),
                    int(item.available),
                )
                for position, item in enumerate(restaurant.menu)
            ],
        )


def _damaged(reason: str) -> RuntimeError:
    return RuntimeError(f"The Catalog database is damaged: {reason}.")


def _read_file(path: Path) -> list[Restaurant]:
    try:
        data = json.loads(path.read_text(encoding="utf-8"), parse_float=Decimal, parse_int=Decimal)
        restaurants = [_from_json(row) for row in _value(data, "restaurants", list)]
        if not restaurants:
            raise ValueError("restaurants must not be empty.")
        if len({r.restaurant_id for r in restaurants}) != len(restaurants):
            raise ValueError("Restaurant IDs must be unique.")
        return restaurants
    except OSError as error:
        raise RuntimeError(f"Could not read {path}.") from error
    except (InvalidOperation, ValueError) as error:
        raise RuntimeError(f"Invalid data in {path}: {error}") from error


def _from_json(row: Any) -> Restaurant:
    return Restaurant(
        restaurant_id=_value(row, "id", str),
        name=_value(row, "name", str),
        cuisine=_value(row, "cuisine", str),
        district=_value(row, "district", str),
        minimum_basket=Money(_value(row, "minimumBasket", Decimal)),
        owner_pin=_value(row, "ownerPin", str),
        opening_hours=_opening_hours(_value(row, "openingHours", dict)),
        menu=[
            MenuItem(
                _value(item, "id", str),
                _value(item, "name", str),
                _value(item, "category", str),
                Money(_value(item, "price", Decimal)),
                _value(item, "available", bool),
            )
            for item in _value(row, "menu", list)
        ],
    )


def _opening_hours(days: dict[str, Any]) -> OpeningHours:
    schedule = {}
    for day, interval in days.items():
        try:
            start, end = interval.split("-")
            schedule[Day[day]] = TimeRange(_time(start), _time(end))
        except (AttributeError, KeyError, ValueError):
            raise ValueError(f"openingHours {day} must look like HH:MM-HH:MM.") from None
    return OpeningHours(schedule)


def _time(text: str) -> time:
    return datetime.strptime(text, "%H:%M").time()


def _value(row: Any, key: str, kind: type) -> Any:
    if not isinstance(row, dict) or not isinstance(row.get(key), kind):
        raise ValueError(f"{key} is missing or has the wrong type.")
    return row[key]
