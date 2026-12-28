import sqlite3
from contextlib import closing
from pathlib import Path
from typing import Self

from .customer_repository import SqliteCustomerRepository
from .district_repository import SqliteDistrictRepository
from .order_repository import SqliteOrderRepository

_SCHEMA = Path(__file__).with_name("schema.sql")
_TABLES = {
    "customers",
    "carts",
    "cart_lines",
    "orders",
    "order_lines",
    "district_settings",
    "district_distances",
}


class SqliteUnitOfWork:
    """One connection and one transaction for each `with` block."""

    def __init__(self, db_path: str | Path) -> None:
        self._db_path = str(db_path)
        self._db: sqlite3.Connection | None = None

    def create_schema(self) -> None:
        try:
            with closing(sqlite3.connect(self._db_path)) as db:
                damage = self._find_damage(db)
        except sqlite3.DatabaseError as error:
            raise RuntimeError(
                f"Cannot open the Ordering database {self._db_path}: {error}"
            ) from error

        if damage is not None:
            raise RuntimeError(
                f"The Ordering database {self._db_path} is damaged: {damage}."
            )

    @staticmethod
    def _find_damage(db: sqlite3.Connection) -> str | None:
        tables = {
            name
            for (name,) in db.execute(
                "SELECT name FROM sqlite_master WHERE type = 'table'"
            )
        }

        missing = _TABLES - tables
        if tables and missing:
            return f"missing table {', '.join(sorted(missing))}"

        db.executescript(
            f"BEGIN;\n{_SCHEMA.read_text(encoding='utf-8')}\nCOMMIT;"
        )

        if db.execute("PRAGMA quick_check").fetchone()[0] != "ok":
            return "integrity check failed"

        if db.execute("PRAGMA foreign_key_check").fetchone() is not None:
            return "broken foreign key"

        try:
            SqliteCustomerRepository(db).all()
            SqliteOrderRepository(db).all()
        except (ArithmeticError, TypeError, ValueError) as error:
            return f"invalid value ({error})"

        return None

    def __enter__(self) -> Self:
        db = sqlite3.connect(self._db_path, isolation_level=None)
        try:
            db.execute("PRAGMA foreign_keys = ON")
            db.execute("BEGIN IMMEDIATE")
        except sqlite3.Error:
            db.close()
            raise

        self._db = db
        self.customers = SqliteCustomerRepository(db)
        self.orders = SqliteOrderRepository(db)
        self.districts = SqliteDistrictRepository(db)
        return self

    def __exit__(self, *exc_info: object) -> None:
        if self._db is None:
            return

        try:
            self.rollback()
        finally:
            self._db.close()
            self._db = None

    def commit(self) -> None:
        if self._db is None or not self._db.in_transaction:
            raise RuntimeError("This unit of work has no open transaction.")
        self._db.commit()

    def rollback(self) -> None:
        if self._db is not None:
            self._db.rollback()