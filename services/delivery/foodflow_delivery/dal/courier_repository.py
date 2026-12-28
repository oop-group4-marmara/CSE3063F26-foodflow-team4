import sqlite3
from pathlib import Path

from ..domain.courier import Courier
from ..domain.repositories import CourierRepository
from .seed_file import read_seed

_SELECT = (
    "SELECT courier_id, name, pin, district, online, current_order_id FROM couriers"
)


class SqliteCourierRepository(CourierRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db

    def seed(self, path: Path) -> None:
        """Load the couriers on first start only. The caller commits."""
        if self._db.execute("SELECT 1 FROM couriers LIMIT 1").fetchone():
            return
        with read_seed(path) as data:
            if not data["couriers"]:
                raise ValueError("couriers must not be empty.")
            for row in data["couriers"]:
                self.add(Courier(row["id"], row["name"], row["pin"], row["district"]))

    def all(self) -> list[Courier]:
        rows = self._db.execute(f"{_SELECT} ORDER BY courier_id")
        return [self._to_courier(row) for row in rows]

    def add(self, courier: Courier) -> None:
        self._db.execute(
            "INSERT INTO couriers "
            "(courier_id, name, pin, district, online, current_order_id) "
            "VALUES (?, ?, ?, ?, ?, ?)",
            (
                courier.courier_id,
                courier.name,
                courier.pin,
                courier.district,
                courier.online,
                courier.current_order_id,
            ),
        )

    def get(self, id: str) -> Courier | None:
        row = self._db.execute(f"{_SELECT} WHERE courier_id = ?", (id,)).fetchone()
        return None if row is None else self._to_courier(row)

    def find_available(self) -> list[Courier]:
        rows = self._db.execute(
            f"{_SELECT} WHERE online = 1 AND current_order_id IS NULL "
            "ORDER BY courier_id"
        )
        return [self._to_courier(row) for row in rows]

    def save(self, courier: Courier) -> None:
        self._db.execute(
            "UPDATE couriers SET name = ?, pin = ?, district = ?, online = ?, "
            "current_order_id = ? WHERE courier_id = ?",
            (
                courier.name,
                courier.pin,
                courier.district,
                courier.online,
                courier.current_order_id,
                courier.courier_id,
            ),
        )

    @staticmethod
    def _to_courier(row: tuple) -> Courier:
        courier_id, name, pin, district, online, current_order_id = row
        return Courier(courier_id, name, pin, district, bool(online), current_order_id)
