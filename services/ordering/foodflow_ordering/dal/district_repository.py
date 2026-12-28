import json
import sqlite3
from decimal import Decimal, InvalidOperation
from itertools import combinations
from pathlib import Path
from typing import Any

from ..domain.district import District
from ..domain.errors import NotFound
from ..domain.repositories import DistrictRepository


class SqliteDistrictRepository(DistrictRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db
        self._db.execute("PRAGMA foreign_keys = ON")

    def seed(self, path: Path) -> None:
        """Load districts only when the Ordering database has no district data."""
        setting = self._db.execute(
            "SELECT same_district_km FROM district_settings WHERE id = 1"
        ).fetchone()

        if setting is not None:
            return

        try:
            data = json.loads(
                Path(path).read_text(encoding="utf-8"),
                parse_float=Decimal,
                parse_int=Decimal,
            )

            names = data["districts"]
            same_district_km = _decimal(data["sameDistrictKm"])
            raw_distances = data["distances"]

            if not isinstance(names, list) or not isinstance(raw_distances, list):
                raise TypeError("districts and distances must be lists.")

            rows = []
            for item in raw_distances:
                if not isinstance(item, dict):
                    raise TypeError("Each distance must be an object.")
                a, b = sorted((item["a"], item["b"]))
                rows.append((a, b, str(_decimal(item["km"]))))

            _validate_complete(names, rows)

            self._db.execute(
                "INSERT INTO district_settings (id, same_district_km) "
                "VALUES (1, ?)",
                (str(same_district_km),),
            )
            self._db.executemany(
                "INSERT INTO districts (name) VALUES (?)", [(name,) for name in names]
            )
            self._db.executemany(
                "INSERT INTO district_distances (a, b, km) "
                "VALUES (?, ?, ?)",
                rows,
            )
        except OSError as error:
            raise RuntimeError(f"Could not read {path}.") from error
        except json.JSONDecodeError as error:
            raise RuntimeError(f"Invalid data in {path}: {error}") from error
        except KeyError as error:
            raise RuntimeError(
                f"Invalid data in {path}: {error.args[0]} is missing."
            ) from error
        except (InvalidOperation, ArithmeticError, TypeError, ValueError) as error:
            raise RuntimeError(f"Invalid data in {path}: {error}") from error

    def check(self) -> None:
        """Refuse stored district data that is damaged or incomplete."""
        names, rows, same_district_km = self._read()
        if not names and not rows and same_district_km is None:
            return  # first start: seed() has not run yet
        if same_district_km is None:
            raise ValueError("the distance inside a district is missing")
        _decimal(same_district_km)
        _validate_complete(names, rows)

    def get(self, name: str) -> District:
        names, rows, same_district_km = self._read()
        if same_district_km is None:
            raise RuntimeError("The Ordering database has no district data.")
        if name not in names:
            raise NotFound("District")

        distances = {}
        for a, b, km in rows:
            if name in (a, b):
                distances[b if a == name else a] = Decimal(km)
        return District(name, distances, Decimal(same_district_km))

    def _read(self) -> tuple[list[str], list[tuple[str, str, str]], str | None]:
        names = [name for (name,) in self._db.execute("SELECT name FROM districts")]
        rows = self._db.execute("SELECT a, b, km FROM district_distances").fetchall()
        setting = self._db.execute(
            "SELECT same_district_km FROM district_settings WHERE id = 1"
        ).fetchone()
        return names, rows, None if setting is None else setting[0]


def _decimal(value: Any) -> Decimal:
    number = value if isinstance(value, Decimal) else Decimal(str(value))
    if not number.is_finite() or number < 0:
        raise ValueError("Distance must be finite and non-negative.")
    return number


def _validate_complete(names: list[str], rows: list[tuple[str, str, str]]) -> None:
    """Check that every two declared districts have one valid distance."""
    if not names:
        raise ValueError("districts must not be empty.")
    if any(not isinstance(name, str) or not name.strip() for name in names):
        raise ValueError("District names must be non-empty.")
    if len(set(names)) != len(names):
        raise ValueError("districts must not repeat a name.")

    pairs = [frozenset((a, b)) for a, b, _ in rows]
    expected = {frozenset(pair) for pair in combinations(names, 2)}
    if set(pairs) != expected or len(pairs) != len(expected):
        raise ValueError("distances must have each pair of districts once.")
    for _, _, km in rows:
        _decimal(km)
