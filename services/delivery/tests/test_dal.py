import json
import sqlite3
from collections.abc import Callable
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


def changed_copy(
    folder: Path, name: str, change: Callable[[dict], object]
) -> Path:
    data = json.loads((DATA / name).read_text(encoding="utf-8"))
    change(data)
    seed = folder / name
    seed.write_text(json.dumps(data), encoding="utf-8")
    return seed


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


@pytest.mark.parametrize(
    ("sql", "reason"),
    [
        ("DROP TABLE waiting", "missing table waiting"),
        ("DROP TABLE district_settings", "missing table district_settings"),
        ("DELETE FROM jobs", "do not match"),
        ("UPDATE couriers SET online = 0", "do not match"),
        ("UPDATE waiting SET order_id = 1001", "do not match"),
        ("UPDATE couriers SET pin = ''", "pin must not be blank"),
        ("UPDATE jobs SET assigned_at = 'late'", "invalid value"),
        ("UPDATE waiting SET queued_at = 'late'", "invalid value"),
        ("UPDATE jobs SET courier_id = 'C99'", "broken foreign key"),
    ],
)
def test_every_kind_of_damage_stops_startup(
    tmp_path: Path, sql: str, reason: str
) -> None:
    path = tmp_path / "delivery.db"
    with new_database(path) as uow:
        give_job(uow, 1001, "C01")
        uow.waiting.enqueue(WaitingEntry(1002, "Kadıköy", NOW))
        uow.commit()
    uow.create_schema()

    with closing(sqlite3.connect(path)) as db, db:
        db.execute(sql)
    with pytest.raises(RuntimeError, match=f"is damaged: .*{reason}"):
        uow.create_schema()


@pytest.mark.parametrize(
    "sql",
    [
        "UPDATE district_distances SET km = 'far' WHERE a = 'Ataşehir'",
        "UPDATE district_distances SET km = '-5' WHERE a = 'Ataşehir'",
        "UPDATE district_settings SET same_district_km = 'NaN'",
        "DELETE FROM district_distances WHERE a = 'Ataşehir' AND b = 'Kadıköy'",
    ],
)
def test_damaged_distances_stop_startup(tmp_path: Path, sql: str) -> None:
    path = tmp_path / "delivery.db"
    new_database(path)
    with closing(sqlite3.connect(path)) as db, db:
        districts = SqliteDistrictRepository(db)
        districts.seed(DATA / "districts.json")
        db.execute(sql)
        with pytest.raises(RuntimeError, match="damaged: invalid district distances"):
            districts.load_map()


@pytest.mark.parametrize(
    ("change", "reason"),
    [
        (lambda data: data.clear(), "couriers is missing"),
        (lambda data: data["couriers"].clear(), "couriers must not be empty"),
        (lambda data: data["couriers"][5].pop("pin"), "pin is missing"),
        (lambda data: data["couriers"][5].update(name=" "), "name must not be blank"),
        (lambda data: data["couriers"][5].update(pin=6655), "pin must not be blank"),
        (lambda data: data["couriers"].append(data["couriers"][0]), "UNIQUE"),
    ],
)
def test_invalid_couriers_stop_startup(
    tmp_path: Path, change: Callable[[dict], object], reason: str
) -> None:
    seed = changed_copy(tmp_path, "couriers.json", change)
    uow = SqliteUnitOfWork(tmp_path / "delivery.db")
    uow.create_schema()
    with pytest.raises(RuntimeError, match=f"Invalid data in .*{reason}"), uow:
        uow.couriers.seed(seed)
    with uow:
        assert uow.couriers.all() == []


@pytest.mark.parametrize(
    ("change", "reason"),
    [
        (lambda data: data.pop("sameDistrictKm"), "sameDistrictKm is missing"),
        (lambda data: data["distances"].clear(), "each pair of districts once"),
        (lambda data: data["distances"].pop(), "each pair of districts once"),
        (lambda data: data["distances"][0].update(km=-1), "non-negative"),
        (lambda data: data["distances"][0].update(km="far"), "Invalid data"),
    ],
)
def test_invalid_distances_stop_startup(
    tmp_path: Path, change: Callable[[dict], object], reason: str
) -> None:
    seed = changed_copy(tmp_path, "districts.json", change)
    path = tmp_path / "delivery.db"
    SqliteUnitOfWork(path).create_schema()
    with closing(sqlite3.connect(path)) as db:
        with pytest.raises(RuntimeError, match=reason):
            SqliteDistrictRepository(db).seed(seed)


@pytest.mark.parametrize("content", [b"", b"{", b"[]", b"\xff"])
def test_a_malformed_or_missing_file_stops_startup(
    tmp_path: Path, content: bytes
) -> None:
    seed = tmp_path / "couriers.json"
    uow = SqliteUnitOfWork(tmp_path / "delivery.db")
    uow.create_schema()
    with pytest.raises(RuntimeError, match="Could not read"), uow:
        uow.couriers.seed(seed)
    seed.write_bytes(content)
    with pytest.raises(RuntimeError, match="Invalid data in"), uow:
        uow.couriers.seed(seed)


def test_a_file_that_is_not_a_database_stops_startup(tmp_path: Path) -> None:
    path = tmp_path / "delivery.db"
    path.write_text("not a database" * 100)
    with pytest.raises(RuntimeError, match="Cannot open the Delivery database"):
        SqliteUnitOfWork(path).create_schema()
