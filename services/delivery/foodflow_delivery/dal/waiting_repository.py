import sqlite3
from datetime import datetime

from ..domain.repositories import WaitingQueueRepository
from ..domain.waiting import WaitingEntry


class SqliteWaitingQueueRepository(WaitingQueueRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db

    def enqueue(self, entry: WaitingEntry) -> None:
        self._db.execute(
            "INSERT INTO waiting (order_id, restaurant_district, queued_at) "
            "VALUES (?, ?, ?)",
            (entry.order_id, entry.restaurant_district, entry.queued_at.isoformat()),
        )

    def list_oldest_first(self) -> list[WaitingEntry]:
        rows = self._db.execute(
            "SELECT order_id, restaurant_district, queued_at FROM waiting "
            "ORDER BY position"
        )
        return [
            WaitingEntry(order_id, district, datetime.fromisoformat(queued_at))
            for order_id, district, queued_at in rows
        ]

    def contains(self, order_id: int) -> bool:
        row = self._db.execute(
            "SELECT 1 FROM waiting WHERE order_id = ?", (order_id,)
        ).fetchone()
        return row is not None

    def remove(self, order_id: int) -> None:
        self._db.execute("DELETE FROM waiting WHERE order_id = ?", (order_id,))
