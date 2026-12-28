import sqlite3
from datetime import datetime

from ..domain.job import Job, JobStatus, JobStatusConflict
from ..domain.repositories import JobRepository

_SELECT = (
    "SELECT order_id, courier_id, restaurant_district, status, "
    "assigned_at, picked_up_at, delivered_at FROM jobs"
)


def _to_text(value: datetime | None) -> str | None:
    return None if value is None else value.isoformat()


def _to_time(value: str | None) -> datetime | None:
    return None if value is None else datetime.fromisoformat(value)


class SqliteJobRepository(JobRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db

    def add(self, job: Job) -> None:
        self._db.execute(
            "INSERT INTO jobs (order_id, courier_id, restaurant_district, status, "
            "assigned_at, picked_up_at, delivered_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            (
                job.order_id,
                job.courier_id,
                job.restaurant_district,
                job.status,
                _to_text(job.assigned_at),
                _to_text(job.picked_up_at),
                _to_text(job.delivered_at),
            ),
        )

    def get_by_order(self, order_id: int) -> Job | None:
        return self._fetch(f"{_SELECT} WHERE order_id = ?", (order_id,))

    def get_active_for_courier(self, id: str) -> Job | None:
        return self._fetch(
            f"{_SELECT} WHERE courier_id = ? AND status <> ?",
            (id, JobStatus.DELIVERED),
        )

    def save(self, job: Job, expected_status: JobStatus) -> None:
        cursor = self._db.execute(
            "UPDATE jobs SET courier_id = ?, restaurant_district = ?, status = ?, "
            "assigned_at = ?, picked_up_at = ?, delivered_at = ? "
            "WHERE order_id = ? AND status = ?",
            (
                job.courier_id,
                job.restaurant_district,
                job.status,
                _to_text(job.assigned_at),
                _to_text(job.picked_up_at),
                _to_text(job.delivered_at),
                job.order_id,
                expected_status,
            ),
        )
        if cursor.rowcount == 0:
            self._db.rollback()
            raise JobStatusConflict(job.order_id, expected_status)

    def delete(self, order_id: int) -> None:
        self._db.execute("DELETE FROM jobs WHERE order_id = ?", (order_id,))

    def _fetch(self, query: str, parameters: tuple) -> Job | None:
        row = self._db.execute(query, parameters).fetchone()
        if row is None:
            return None
        order_id, courier_id, district, status, assigned, picked_up, delivered = row
        return Job(
            order_id,
            courier_id,
            district,
            JobStatus(status),
            datetime.fromisoformat(assigned),
            _to_time(picked_up),
            _to_time(delivered),
        )
