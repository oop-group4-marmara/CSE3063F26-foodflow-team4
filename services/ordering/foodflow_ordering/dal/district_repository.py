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

            same_district_km = _decimal(data["sameDistrictKm"])
            raw_distances = data["distances"]

            if not isinstance(raw_distances, list):
                raise ValueError("distances must be a list.")

            rows = []
            for item in raw_distances:
                if not isinstance(item, dict):
                    raise ValueError("Each distance must be an object.")

                a = item["a"]
                b = item["b"]
                if not isinstance(a, str) or not a or not isinstance(b, str) or not b:
                    raise ValueError("District names must be non-empty.")

                a, b = sorted((a, b))
                rows.append((a, b, str(_decimal(item["km"]))))

            _validate_complete(rows, same_district_km)

            self._db.execute(
                "INSERT INTO district_settings (id, same_district_km) "
                "VALUES (1, ?)",
                (str(same_district_km),),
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

    def get(self, name: str) -> District:
        setting = self._db.execute(
            "SELECT same_district_km FROM district_settings WHERE id = 1"
        ).fetchone()

        if setting is None:
            raise RuntimeError("The Ordering database has no district data.")

        rows = self._db.execute(
            "SELECT a, b, km FROM district_distances"
        ).fetchall()

        try:
            same = Decimal(setting[0])
            names = {value for a, b, _ in rows for value in (a, b)}

            if name not in names:
                raise NotFound("District")

            distances = {}
            for a, b, km in rows:
                value = Decimal(km)
                distances[a] = value if a == name else distances.get(a, value)
                distances[b] = value if b == name else distances.get(b, value)

            directed = {}
            for a, b, km in rows:
                value = Decimal(km)
                directed[a, b] = value
                directed[b, a] = value

            own_distances = {
                destination: directed[name, destination]
                for destination in names
                if destination != name
            }

            return District(
                name=name,
                distances=own_distances,
                same_district_km=same,
            )
        except NotFound:
            raise
        except (InvalidOperation, ArithmeticError, TypeError, ValueError) as error:
            raise RuntimeError(
                "The Ordering database has damaged district data."
            ) from error


def _decimal(value: Any) -> Decimal:
    number = value if isinstance(value, Decimal) else Decimal(str(value))
    if not number.is_finite() or number < 0:
        raise ValueError("Distance must be finite and non-negative.")
    return number


def _validate_complete(
    rows: list[tuple[str, str, str]],
    same_district_km: Decimal,
) -> None:
    if not rows:
        raise ValueError("distances must not be empty.")

    names = {name for a, b, _ in rows for name in (a, b)}
    pairs = {frozenset((a, b)) for a, b, _ in rows}

    expected = {
        frozenset(pair)
        for pair in combinations(names, 2)
    }

    if pairs != expected or len(rows) != len(expected):
        raise ValueError("distances must have each pair of districts once.")

    for a, b, km in rows:
        if not isinstance(a, str) or not a or not isinstance(b, str) or not b:
            raise ValueError("District names must be non-empty.")
        _decimal(km)

    _decimal(same_district_km)