import sqlite3
from contextlib import closing
from datetime import datetime, timedelta
from decimal import Decimal
from pathlib import Path

import pytest

import foodflow_delivery
from foodflow_delivery.dal.district_repository import SqliteDistrictRepository
from foodflow_delivery.dal.unit_of_work import SqliteUnitOfWork
from foodflow_delivery.domain.job import Job, JobStatus, JobStatusConflict
from foodflow_delivery.domain.waiting import WaitingEntry

DATA = Path(foodflow_delivery.__file__).parent / "data"
NOW = datetime(2026, 11, 20, 21, 30)


def new_database(path: Path) -> SqliteUnitOfWork:
    uow = SqliteUnitOfWork(path)
    uow.create_schema()
    with uow:
        uow.couriers.seed(DATA / "couriers.json")
        uow.commit()
    return uow


def give_job(uow: SqliteUnitOfWork, order_id: int, courier_id: str) -> Job:
    courier = uow.couriers.get(courier_id)
    assert courier is not None
    courier.go_online()
    courier.take_job(order_id)
    job = Job(order_id, courier_id, "Kadıköy", JobStatus.ASSIGNED, NOW)
    uow.jobs.add(job)
    uow.couriers.save(courier)
    return job


def test_round_trip_survives_a_restart(tmp_path: Path) -> None:
    path = tmp_path / "delivery.db"
    with new_database(path) as uow:
        job = give_job(uow, 1001, "C01")
        uow.waiting.enqueue(
            WaitingEntry(1003, "Şişli", NOW + timedelta(minutes=20))
        )
        uow.waiting.enqueue(WaitingEntry(1002, "Kadıköy", NOW))
        uow.commit()

    # A second start must not load the couriers again.
    with new_database(path) as uow:
        courier = uow.couriers.get("C01")
        assert courier is not None
        assert courier.online and courier.current_order_id == 1001
        assert courier.name == "Ahmet Kaya" and courier.district == "Kadıköy"
        assert uow.jobs.get_by_order(1001) == job
        assert uow.jobs.get_active_for_courier("C01") == job
        assert [e.order_id for e in uow.waiting.list_oldest_first()] == [1003, 1002]
        assert uow.waiting.contains(1002)
        assert uow.couriers.find_available() == []

        job.pick_up(NOW)
        uow.jobs.save(job, JobStatus.ASSIGNED)
        job.deliver(NOW)
        uow.jobs.save(job, JobStatus.PICKED_UP)
        courier.finish_job(1001, "Üsküdar")
        uow.couriers.save(courier)
        uow.waiting.remove(1003)
        uow.commit()

    with new_database(path) as uow:
        assert uow.jobs.get_by_order(1001) == job  # assignment history
        assert uow.jobs.get_active_for_courier("C01") is None
        assert [c.courier_id for c in uow.couriers.find_available()] == ["C01"]
        assert [e.order_id for e in uow.waiting.list_oldest_first()] == [1002]


def test_without_commit_nothing_is_saved(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "delivery.db")
    with uow:
        give_job(uow, 1001, "C01")

    with uow:
        assert uow.jobs.get_by_order(1001) is None
        courier = uow.couriers.get("C01")
        assert courier is not None and not courier.online


def test_stale_status_is_refused_and_rolled_back(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "delivery.db")
    with uow:
        job = give_job(uow, 1001, "C01")
        uow.commit()

    job.pick_up(NOW)
    with pytest.raises(JobStatusConflict), uow:
        uow.waiting.enqueue(WaitingEntry(1002, "Kadıköy", NOW))
        uow.jobs.save(job, JobStatus.PICKED_UP)

    with uow:
        stored = uow.jobs.get_by_order(1001)
        assert stored is not None and stored.status is JobStatus.ASSIGNED
        assert not uow.waiting.contains(1002)


def test_unit_of_work_takes_the_write_lock_at_once(tmp_path: Path) -> None:
    path = tmp_path / "delivery.db"
    with new_database(path):
        with closing(sqlite3.connect(path, timeout=0)) as other:
            with pytest.raises(sqlite3.OperationalError):
                other.execute("BEGIN IMMEDIATE")


def test_district_map_round_trip(tmp_path: Path) -> None:
    path = tmp_path / "delivery.db"
    new_database(path)
    with closing(sqlite3.connect(path)) as db, db:
        SqliteDistrictRepository(db).seed(DATA / "districts.json")
    with closing(sqlite3.connect(path)) as db:
        districts = SqliteDistrictRepository(db).load_map()

    assert districts.distance_km("Üsküdar", "Kadıköy") == Decimal("5.2")
    assert districts.distance_km("Şişli", "Şişli") == Decimal("2.0")


def test_damaged_state_stops_startup(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "delivery.db")
    with uow:
        courier = uow.couriers.get("C01")
        assert courier is not None
        courier.current_order_id = 1001  # no such job
        uow.couriers.save(courier)
        uow.commit()

    with pytest.raises(RuntimeError, match="damaged"):
        uow.create_schema()
