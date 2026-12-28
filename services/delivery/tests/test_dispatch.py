from datetime import datetime, timedelta
from decimal import Decimal

import pytest

from foodflow_delivery.domain.courier import Courier
from foodflow_delivery.domain.dispatcher import Dispatcher
from foodflow_delivery.domain.district_map import DistrictMap
from foodflow_delivery.domain.errors import Conflict, InvalidRequest
from foodflow_delivery.domain.job import Job, JobStatus
from foodflow_delivery.domain.waiting import WaitingEntry

NOW = datetime(2026, 11, 20, 21, 30)


@pytest.fixture
def districts() -> DistrictMap:
    return DistrictMap(
        {
            frozenset(("Kadıköy", "Üsküdar")): Decimal("5.2"),
            frozenset(("Kadıköy", "Beşiktaş")): Decimal("9.5"),
            frozenset(("Üsküdar", "Beşiktaş")): Decimal("7.0"),
        },
        Decimal("2.0"),
    )


def courier(courier_id: str, district: str, **state: object) -> Courier:
    return Courier(courier_id, courier_id, "1111", district, **{"online": True, **state})


def test_nearest_courier_wins(districts: DistrictMap) -> None:
    far, near = courier("C01", "Beşiktaş"), courier("C02", "Üsküdar")

    assert Dispatcher(districts).choose_courier([far, near], "Kadıköy") is near


def test_tie_goes_to_lowest_id(districts: DistrictMap) -> None:
    candidates = [courier("C06", "Kadıköy"), courier("C01", "Kadıköy")]

    chosen = Dispatcher(districts).choose_courier(candidates, "Kadıköy")

    assert chosen is not None and chosen.courier_id == "C01"


def test_offline_and_busy_couriers_are_skipped(districts: DistrictMap) -> None:
    candidates = [
        courier("C01", "Kadıköy", online=False),
        courier("C02", "Kadıköy", current_order_id=1001),
    ]

    assert Dispatcher(districts).choose_courier(candidates, "Kadıköy") is None


def test_oldest_waiting_order_is_chosen(districts: DistrictMap) -> None:
    # The service restarted between the two orders, so the clock went back.
    older = WaitingEntry(1002, "Kadıköy", NOW + timedelta(minutes=20))
    newer = WaitingEntry(1003, "Kadıköy", NOW)

    assert Dispatcher(districts).choose_waiting([older, newer]) is older
    assert Dispatcher(districts).choose_waiting([]) is None


def test_unknown_district_is_refused(districts: DistrictMap) -> None:
    assert not districts.knows("Nowhere")
    with pytest.raises(InvalidRequest):
        districts.distance_km("Nowhere", "Nowhere")


def test_courier_has_one_job_and_stays_online_with_it() -> None:
    busy = courier("C01", "Kadıköy")
    busy.take_job(1001)

    with pytest.raises(Conflict):
        busy.take_job(1002)
    with pytest.raises(Conflict):
        busy.go_offline()
    assert busy.online and busy.current_order_id == 1001


def test_finishing_a_job_moves_the_courier() -> None:
    busy = courier("C01", "Kadıköy", current_order_id=1001)

    busy.finish_job(1001, "Üsküdar")

    assert busy.is_available and busy.district == "Üsküdar"


def test_job_cannot_skip_pick_up() -> None:
    job = Job(1001, "C01", "Kadıköy", JobStatus.ASSIGNED, NOW)

    with pytest.raises(Conflict):
        job.deliver(NOW)
    assert job.status is JobStatus.ASSIGNED
