import sqlite3
from contextlib import closing
from pathlib import Path
from typing import Self

from ..domain.repositories import UnitOfWork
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
    "districts",
    "district_distances",
}

# Carts and orders whose parts do not belong together.
_MISMATCH = """
SELECT 1 FROM customers AS c LEFT JOIN carts USING (customer_id)
 WHERE (restaurant_id IS NULL) = EXISTS (
       SELECT 1 FROM cart_lines AS l WHERE l.customer_id = c.customer_id)
UNION ALL
SELECT 1 FROM orders
 WHERE (status IN ('ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED'))
       <> (accepted_at IS NOT NULL)
    OR (accepted_at IS NULL) <> (prep_minutes IS NULL)
    OR (status = 'REJECTED') <> (reason IS NOT NULL)
"""


class SqliteUnitOfWork(UnitOfWork):
    """One connection and one transaction for each `with` block.

    A read-only unit of work does not wait for a writer and cannot block one. With
    lock_on_save, the transaction starts at the first change instead of at once, so
    that another service can be called before it.
    """

    customers: SqliteCustomerRepository
    orders: SqliteOrderRepository
    districts: SqliteDistrictRepository

    def __init__(
        self, db_path: str | Path, *, read_only: bool = False, lock_on_save: bool = False
    ) -> None:
        self._db_path = str(db_path)
        self._read_only = read_only
        self._lock_on_save = lock_on_save
        self._db: sqlite3.Connection | None = None

    def create_schema(self) -> None:
        """Create the tables on first start and refuse damaged state (BR-18)."""
        try:
            with closing(sqlite3.connect(self._db_path)) as db:
                damage = self._find_damage(db)
                if damage is None:
                    # Readers keep their own snapshot, so they and a writer never wait.
                    db.execute("PRAGMA journal_mode = WAL")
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

        if db.execute(_MISMATCH).fetchone() is not None:
            return "a cart or order is incomplete"

        try:
            # Read every row now, so that an invalid value cannot fail a request later.
            SqliteCustomerRepository(db).all()
            SqliteOrderRepository(db, db.rollback).all()
            SqliteDistrictRepository(db).check()
        except (ArithmeticError, RuntimeError, TypeError, ValueError) as error:
            return f"invalid value ({error})"

        return None

    def __enter__(self) -> Self:
        # With IMMEDIATE, sqlite3 sends BEGIN IMMEDIATE itself before the first change.
        db = sqlite3.connect(
            self._db_path, isolation_level="IMMEDIATE" if self._lock_on_save else None
        )
        try:
            db.execute("PRAGMA foreign_keys = ON")
            if self._read_only:
                db.execute("PRAGMA query_only = ON")
                db.execute("BEGIN")
            elif not self._lock_on_save:
                db.execute("BEGIN IMMEDIATE")
        except sqlite3.Error:
            db.close()
            raise

        self._db = db
        self.customers = SqliteCustomerRepository(db)
        self.orders = SqliteOrderRepository(db, self.rollback)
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
        """End this unit of work. Nothing can be saved after it."""
        if self._db is not None:
            self._db.rollback()
            # Without a transaction, SQLite would save each later write at once.
            self._db.execute("PRAGMA query_only = ON")
