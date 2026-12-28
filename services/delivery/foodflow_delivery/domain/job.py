from dataclasses import dataclass
from datetime import datetime
from enum import StrEnum

from .errors import Conflict
from .order_info import OrderInfo


class JobStatus(StrEnum):
    ASSIGNED = "ASSIGNED"
    PICKED_UP = "PICKED_UP"
    DELIVERED = "DELIVERED"


class JobStatusConflict(Conflict):
    """The stored job no longer has the status the caller started from."""

    def __init__(self, order_id: int, expected_status: JobStatus) -> None:
        self.order_id = order_id
        self.expected_status = expected_status
        super().__init__(f"Order #{order_id} changed. Refresh the job.")


# GRASP Information Expert: Job owns its transitions.
@dataclass
class Job:
    order_id: int
    courier_id: str
    restaurant_district: str
    status: JobStatus
    assigned_at: datetime
    picked_up_at: datetime | None = None
    delivered_at: datetime | None = None

    def belongs_to(self, courier_id: str) -> bool:
        return self.courier_id == courier_id

    def pick_up(self, at: datetime) -> None:
        self.ensure_unstarted()
        self.status = JobStatus.PICKED_UP
        self.picked_up_at = at

    def deliver(self, at: datetime) -> None:
        if self.status is not JobStatus.PICKED_UP:
            raise Conflict(f"Order #{self.order_id} is {self.status}, not PICKED_UP.")
        self.status = JobStatus.DELIVERED
        self.delivered_at = at

    def ensure_unstarted(self) -> None:
        if self.status is not JobStatus.ASSIGNED:
            raise Conflict(f"Order #{self.order_id} is already {self.status}.")

    def has_reached(self, target: JobStatus) -> bool:
        return self.status is target


@dataclass(frozen=True)
class JobView:
    job: Job
    order: OrderInfo
