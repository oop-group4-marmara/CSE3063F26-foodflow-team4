from dataclasses import dataclass
from datetime import datetime


@dataclass(frozen=True)
class WaitingEntry:
    order_id: int
    restaurant_district: str
    queued_at: datetime


@dataclass(frozen=True)
class AssignmentResult:
    order_id: int
    courier_id: str | None

    @property
    def is_waiting(self) -> bool:
        return self.courier_id is None
