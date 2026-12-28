import json
import sqlite3
from decimal import Decimal
from pathlib import Path

from ..domain.district_map import DistrictMap
from ..domain.repositories import DistrictRepository


class SqliteDistrictRepository(DistrictRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db

    def seed(self, path: Path) -> None:
        """Load the distances on first start only. The caller commits."""
        if self._db.execute("SELECT 1 FROM district_settings").fetchone():
            return
        data = json.loads(path.read_text(encoding="utf-8"), parse_float=Decimal)
        self._db.execute(
            "INSERT INTO district_settings (id, same_district_km) VALUES (1, ?)",
            (str(data["sameDistrictKm"]),),
        )
        self._db.executemany(
            "INSERT INTO district_distances (a, b, km) VALUES (?, ?, ?)",
            [(row["a"], row["b"], str(row["km"])) for row in data["distances"]],
        )

    def load_map(self) -> DistrictMap:
        setting = self._db.execute(
            "SELECT same_district_km FROM district_settings"
        ).fetchone()
        rows = self._db.execute("SELECT a, b, km FROM district_distances").fetchall()
        if setting is None or not rows:
            raise RuntimeError("The Delivery database has no district distances.")
        return DistrictMap(
            {frozenset((a, b)): Decimal(km) for a, b, km in rows}, Decimal(setting[0])
        )
