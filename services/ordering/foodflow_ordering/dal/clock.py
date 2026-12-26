import os
from datetime import datetime, timedelta
from time import monotonic

from ..domain.clock import Clock


class AppClock(Clock):
    """Advance from FOODFLOW_TIME or the local time at startup."""

    def __init__(self) -> None:
        value = os.getenv("FOODFLOW_TIME")
        if value is None:
            self._start = datetime.now()
        else:
            try:
                self._start = datetime.strptime(value, "%Y-%m-%dT%H:%M")
            except ValueError as error:
                raise ValueError("FOODFLOW_TIME must use YYYY-MM-DDTHH:MM") from error
        self._monotonic_start = monotonic()

    def now(self) -> datetime:
        elapsed = monotonic() - self._monotonic_start
        return self._start + timedelta(seconds=elapsed)
