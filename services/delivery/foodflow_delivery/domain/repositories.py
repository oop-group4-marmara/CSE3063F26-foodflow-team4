"""Protocols the domain owns and the DAL implements (SOLID DIP, ISP)."""

from typing import Protocol, Self

from .courier import Courier
from .district_map import DistrictMap
from .job import Job, JobStatus
from .waiting import WaitingEntry


class CourierRepository(Protocol):
    def add(self, courier: Courier) -> None: ...

    def get(self, id: str) -> Courier | None: ...

    def find_available(self) -> list[Courier]: ...

    def save(self, courier: Courier) -> None: ...


class JobRepository(Protocol):
    def add(self, job: Job) -> None: ...

    def get_by_order(self, order_id: int) -> Job | None: ...

    def get_active_for_courier(self, id: str) -> Job | None: ...

    def save(self, job: Job, expected_status: JobStatus) -> None:
        """Raise JobStatusConflict unless the stored status is the expected one."""
        ...

    def delete(self, order_id: int) -> None: ...


class WaitingQueueRepository(Protocol):
    def enqueue(self, entry: WaitingEntry) -> None: ...

    def list_oldest_first(self) -> list[WaitingEntry]: ...

    def contains(self, order_id: int) -> bool: ...

    def remove(self, order_id: int) -> None: ...


class DistrictRepository(Protocol):
    def load_map(self) -> DistrictMap: ...


class UnitOfWork(Protocol):
    """One transaction. Leaving it without commit() discards its changes."""

    couriers: CourierRepository
    jobs: JobRepository
    waiting: WaitingQueueRepository

    def __enter__(self) -> Self: ...

    def __exit__(self, *exc_info: object) -> None: ...

    def commit(self) -> None: ...

    def rollback(self) -> None: ...
