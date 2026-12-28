import sqlite3
from contextlib import closing
from pathlib import Path
from typing import Self

from ..domain.repositories import UnitOfWork
from .courier_repository import SqliteCourierRepository
from .job_repository import SqliteJobRepository
from .waiting_repository import SqliteWaitingQueueRepository

_SCHEMA = Path(__file__).with_name("schema.sql")

# Couriers and unfinished jobs that disagree about who holds which order.
_MISMATCH = """
SELECT 1 FROM couriers AS c
 WHERE c.current_order_id IS NOT NULL AND NOT EXISTS (
       SELECT 1 FROM jobs AS j WHERE j.order_id = c.current_order_id
          AND j.courier_id = c.courier_id AND j.status <> 'DELIVERED')
UNION ALL
SELECT 1 FROM jobs AS j JOIN couriers AS c USING (courier_id)
 WHERE j.status <> 'DELIVERED' AND c.current_order_id IS NOT j.order_id
"""


class SqliteUnitOfWork(UnitOfWork):
    """One connection and one transaction for each `with` block."""

    couriers: SqliteCourierRepository
    jobs: SqliteJobRepository
    waiting: SqliteWaitingQueueRepository

    def __init__(self, db_path: str | Path) -> None:
        self._db_path = str(db_path)
        self._db: sqlite3.Connection | None = None

    def create_schema(self) -> None:
        """Create missing tables and refuse to start on damaged state (BR-18)."""
        try:
            with closing(sqlite3.connect(self._db_path)) as db:
                db.executescript(_SCHEMA.read_text(encoding="utf-8"))
                damaged = (
                    db.execute("PRAGMA quick_check").fetchone()[0] != "ok"
                    or db.execute("PRAGMA foreign_key_check").fetchone() is not None
                    or db.execute(_MISMATCH).fetchone() is not None
                )
        except sqlite3.DatabaseError as error:
            raise RuntimeError(
                f"Cannot open the Delivery database {self._db_path}: {error}"
            ) from error
        if damaged:
            raise RuntimeError(f"The Delivery database {self._db_path} is damaged.")

    def __enter__(self) -> Self:
        # isolation_level=None: the only BEGIN is the one below.
        db = sqlite3.connect(self._db_path, isolation_level=None)
        try:
            db.execute("PRAGMA foreign_keys = ON")
            db.execute("BEGIN IMMEDIATE")
        except sqlite3.Error:
            db.close()
            raise
        self._db = db
        self.couriers = SqliteCourierRepository(db)
        self.jobs = SqliteJobRepository(db)
        self.waiting = SqliteWaitingQueueRepository(db)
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
