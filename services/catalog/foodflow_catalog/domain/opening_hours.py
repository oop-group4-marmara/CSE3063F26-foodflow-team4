from __future__ import annotations

from calendar import Day
from collections.abc import Mapping
from dataclasses import dataclass
from datetime import datetime, time
from types import MappingProxyType


@dataclass(frozen=True)
class TimeRange:
    """Include the start and exclude the end. Equal times describe an empty interval."""

    start: time
    end: time

    def __post_init__(self) -> None:
        if not isinstance(self.start, time) or not isinstance(self.end, time):
            raise ValueError("Start and end times are required.")

    def runs_past_midnight(self) -> bool:
        return self.end < self.start

    def covers_on_start_day(self, at: time) -> bool:
        return at >= self.start and (self.runs_past_midnight() or at < self.end)

    def covers_on_next_day(self, at: time) -> bool:
        return self.runs_past_midnight() and at < self.end


@dataclass(frozen=True)
class OpeningHours:
    """A day without an interval is closed."""

    schedule: Mapping[Day, TimeRange]

    def __post_init__(self) -> None:
        object.__setattr__(self, "schedule", MappingProxyType(dict(self.schedule)))

    def __deepcopy__(self, memo: dict[int, object]) -> OpeningHours:
        # The value is immutable and Python cannot copy a read-only mapping.
        return self

    def is_open(self, at: datetime) -> bool:
        day = Day(at.weekday())
        today = self.schedule.get(day)
        yesterday = self.schedule.get(Day((day - 1) % 7))
        return (today is not None and today.covers_on_start_day(at.time())) or (
            yesterday is not None and yesterday.covers_on_next_day(at.time())
        )
