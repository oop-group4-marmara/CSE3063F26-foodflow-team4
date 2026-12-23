from datetime import datetime, timedelta
from unittest.mock import patch

import pytest

from foodflow_ordering.dal import clock
from foodflow_ordering.domain.clock import Clock


def test_starts_at_foodflow_time_and_advances(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("FOODFLOW_TIME", "2026-11-20T21:30")
    start = datetime(2026, 11, 20, 21, 30)

    with patch.object(clock, "monotonic", side_effect=[10.0, 10.0, 12.5]):
        app_clock = clock.AppClock()
        assert app_clock.now() == start
        assert app_clock.now() == start + timedelta(seconds=2.5)


def test_falls_back_to_system_time(
    monkeypatch: pytest.MonkeyPatch, fixed_clock: Clock
) -> None:
    monkeypatch.delenv("FOODFLOW_TIME", raising=False)
    with (
        patch.object(clock, "datetime") as system,
        patch.object(clock, "monotonic", side_effect=[10.0, 10.0, 70.0]),
    ):
        system.now.return_value = fixed_clock.now()
        app_clock = clock.AppClock()
        assert app_clock.now() == fixed_clock.now()
        assert app_clock.now() == fixed_clock.now() + timedelta(minutes=1)
        system.now.assert_called_once_with()
