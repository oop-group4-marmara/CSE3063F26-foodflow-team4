from dataclasses import dataclass
from datetime import datetime

import pytest

from foodflow_delivery.domain.clock import Clock


@dataclass(frozen=True)
class FixedClock(Clock):
    instant: datetime

    def now(self) -> datetime:
        return self.instant


@pytest.fixture
def fixed_clock() -> FixedClock:
    return FixedClock(datetime(2026, 11, 20, 21, 30))
