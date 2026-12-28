import sqlite3
from decimal import Decimal
from itertools import combinations
from pathlib import Path

from ..domain.district_map import DistrictMap
from ..domain.repositories import DistrictRepository
from .seed_file import read_seed


class SqliteDistrictRepository(DistrictRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db

    def seed(self, path: Path) -> None:
        """Load the distances on first start only. The caller commits."""
        if self._db.execute("SELECT 1 FROM district_settings").fetchone():
            return
        with read_seed(path) as data:
            same_district_km = str(data["sameDistrictKm"])
            rows = [(row["a"], row["b"], str(row["km"])) for row in data["distances"]]
            _to_map(rows, same_district_km)
            self._db.execute(
                "INSERT INTO district_settings (id, same_district_km) VALUES (1, ?)",
                (same_district_km,),
            )
            self._db.executemany(
                "INSERT INTO district_distances (a, b, km) VALUES (?, ?, ?)", rows
            )

    def load_map(self) -> DistrictMap:
        setting = self._db.execute(
            "SELECT same_district_km FROM district_settings"
        ).fetchone()
        rows = self._db.execute("SELECT a, b, km FROM district_distances").fetchall()
        if setting is None or not rows:
            raise RuntimeError("The Delivery database has no district distances.")
        try:
            return _to_map(rows, setting[0])
        except (ArithmeticError, ValueError) as error:
            raise RuntimeError(
                "The Delivery database is damaged: invalid district distances."
            ) from error


def _to_map(rows: list[tuple[str, str, str]], same_district_km: str) -> DistrictMap:
    distances = {frozenset((a, b)): _to_km(km) for a, b, km in rows}
    districts = {name for a, b, _ in rows for name in (a, b)}
    pairs = {frozenset(pair) for pair in combinations(districts, 2)}
    if not pairs or distances.keys() != pairs or len(rows) != len(pairs):
        raise ValueError("distances must have each pair of districts once.")
    return DistrictMap(distances, _to_km(same_district_km))


def _to_km(text: str) -> Decimal:
    km = Decimal(text)
    if not km.is_finite() or km < 0:
        raise ValueError("Distance must be finite and non-negative.")
    return km
