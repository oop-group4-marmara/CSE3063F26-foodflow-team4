from copy import deepcopy
from datetime import timedelta
from decimal import Decimal

import pytest

from foodflow_delivery.domain.courier import Courier
from foodflow_delivery.domain.delivery_desk import DeliveryDesk
from foodflow_delivery.domain.dispatcher import Dispatcher
from foodflow_delivery.domain.district_map import DistrictMap
from foodflow_delivery.domain.errors import (
    Conflict,
    GatewayRefused,
    GatewayUnavailable,
    InvalidRequest,
    NotFound,
)
from foodflow_delivery.domain.job import Job, JobStatus, JobStatusConflict
from foodflow_delivery.domain.order_info import OrderInfo, OrderStatus
from foodflow_delivery.domain.waiting import WaitingEntry


class Store:
    def __init__(self) -> None:
        self.couriers: dict[str, Courier] = {
            cid: Courier(cid, cid, "1111", "Kadıköy") for cid in ("C01", "C06")
        }
        self.jobs: dict[int, Job] = {}
        self.queue: dict[int, WaitingEntry] = {}


class FakeCouriers:
    def __init__(self, rows: dict[str, Courier]) -> None:
        self.rows = rows

    def add(self, courier: Courier) -> None:
        self.rows[courier.courier_id] = deepcopy(courier)

    def get(self, id: str) -> Courier | None:
        return deepcopy(self.rows.get(id))

    def find_available(self) -> list[Courier]:
        return [deepcopy(c) for c in self.rows.values() if c.is_available]

    save = add


class FakeJobs:
    def __init__(self, rows: dict[int, Job]) -> None:
        self.rows = rows

    def add(self, job: Job) -> None:
        self.rows[job.order_id] = deepcopy(job)

    def get_by_order(self, order_id: int) -> Job | None:
        return deepcopy(self.rows.get(order_id))

    def get_active_for_courier(self, id: str) -> Job | None:
        for job in self.rows.values():
            if job.courier_id == id and job.status is not JobStatus.DELIVERED:
                return deepcopy(job)
        return None

    def save(self, job: Job, expected_status: JobStatus) -> None:
        stored = self.rows.get(job.order_id)
        if stored is None or stored.status is not expected_status:
            raise JobStatusConflict(job.order_id, expected_status)
        self.add(job)

    def delete(self, order_id: int) -> None:
        del self.rows[order_id]


class FakeQueue:
    def __init__(self, rows: dict[int, WaitingEntry]) -> None:
        self.rows = rows

    def enqueue(self, entry: WaitingEntry) -> None:
        self.rows[entry.order_id] = entry

    def list_oldest_first(self) -> list[WaitingEntry]:
        return list(self.rows.values())

    def contains(self, order_id: int) -> bool:
        return order_id in self.rows

    def remove(self, order_id: int) -> None:
        del self.rows[order_id]


class FakeUnitOfWork:
    """Works on a copy of the store; only commit() writes it back."""

    def __init__(self, store: Store) -> None:
        self.store = store

    def __enter__(self) -> "FakeUnitOfWork":
        self.work = deepcopy(self.store)
        self.couriers = FakeCouriers(self.work.couriers)
        self.jobs = FakeJobs(self.work.jobs)
        self.waiting = FakeQueue(self.work.queue)
        return self

    def __exit__(self, *exc_info: object) -> None:
        pass

    def commit(self) -> None:
        self.store.__dict__.update(deepcopy(self.work.__dict__))

    def rollback(self) -> None:
        pass


class FakeOrderingGateway:
    def __init__(self) -> None:
        self.calls: list[str] = []
        self.status = OrderStatus.READY
        self.error: Exception | None = None

    def _call(self, name: str) -> None:
        self.calls.append(name)
        if self.error is not None:
            raise self.error

    def mark_picked_up(self, order_id: int) -> None:
        self._call("picked-up")

    def mark_delivered(self, order_id: int) -> str:
        self._call("delivered")
        return "Üsküdar"

    def job_details(self, order_id: int) -> OrderInfo:
        self.calls.append("job")
        return OrderInfo(
            "R01", "Test", "Kadıköy", "Üsküdar", "Street 1", self.status
        )


REFUSED = GatewayRefused("Ordering", 409, "Not allowed.")


@pytest.fixture
def store() -> Store:
    return Store()


@pytest.fixture
def ordering() -> FakeOrderingGateway:
    return FakeOrderingGateway()


@pytest.fixture
def desk(store, ordering, fixed_clock) -> DeliveryDesk:
    districts = DistrictMap(
        {frozenset(("Kadıköy", "Üsküdar")): Decimal("5.2")}, Decimal("2.0")
    )
    return DeliveryDesk(
        lambda: FakeUnitOfWork(store),
        ordering,
        Dispatcher(districts),
        districts,
        fixed_clock,
    )


@pytest.fixture
def assigned(desk: DeliveryDesk) -> DeliveryDesk:
    desk.go_online("C01")
    desk.assign(1001, "Kadıköy")
    return desk


def test_login_and_id_refusals(desk) -> None:
    assert desk.login("C01", "1111").courier_id == "C01"
    with pytest.raises(InvalidRequest):
        desk.login("C01", "9999")
    with pytest.raises(InvalidRequest):
        desk.login("x", "1111")
    with pytest.raises(NotFound):
        desk.login("C99", "1111")


def test_waiting_order_is_handed_over_when_courier_goes_online(desk, store) -> None:
    assert desk.assign(1001, "Kadıköy").is_waiting
    assert desk.assignment_for(1001).is_waiting

    assert desk.go_online("C01").current_order_id == 1001
    assert not store.queue


def test_oldest_order_is_handed_over_after_a_restart(desk, store, fixed_clock) -> None:
    now = fixed_clock.now()
    for order_id, queued_at in ((1001, now + timedelta(minutes=20)), (1002, now)):
        store.queue[order_id] = WaitingEntry(order_id, "Kadıköy", queued_at)

    assert desk.go_online("C01").current_order_id == 1001


def test_assign_is_idempotent(assigned, store) -> None:
    assert assigned.assign(1001, "Kadıköy").courier_id == "C01"
    assert len(store.jobs) == 1


def test_assignment_refusals(desk) -> None:
    with pytest.raises(InvalidRequest):
        desk.assign(1001, "Nowhere")
    with pytest.raises(InvalidRequest):
        desk.assign(0, "Kadıköy")
    with pytest.raises(NotFound):
        desk.assignment_for(1001)


def test_only_assigned_courier_picks_up(assigned, ordering) -> None:
    with pytest.raises(Conflict, match="assigned to C01"):
        assigned.pick_up("C06", 1001)
    with pytest.raises(Conflict):
        assigned.deliver("C01", 1001)
    assert ordering.calls == []


def test_delivery_moves_courier_and_takes_next_order(assigned, store) -> None:
    assigned.assign(1002, "Kadıköy")
    assigned.pick_up("C01", 1001)

    assert assigned.deliver("C01", 1001).status is JobStatus.DELIVERED

    courier = store.couriers["C01"]
    assert (courier.district, courier.current_order_id) == ("Üsküdar", 1002)
    assert assigned.assignment_for(1001).courier_id == "C01"


def test_replays_do_not_call_ordering(assigned, ordering) -> None:
    first = assigned.pick_up("C01", 1001)
    assert assigned.pick_up("C01", 1001) == first
    done = assigned.deliver("C01", 1001)
    assert assigned.deliver("C01", 1001) == done

    assert ordering.calls == ["picked-up", "delivered"]


def test_replay_known_only_to_ordering_is_saved(assigned, ordering, store) -> None:
    ordering.error = REFUSED
    ordering.status = OrderStatus.PICKED_UP
    assert assigned.pick_up("C01", 1001).status is JobStatus.PICKED_UP

    ordering.status = OrderStatus.DELIVERED
    assert assigned.deliver("C01", 1001).status is JobStatus.DELIVERED
    assert store.couriers["C01"].district == "Üsküdar"


@pytest.mark.parametrize("status", [OrderStatus.CANCELLED, OrderStatus.REJECTED])
def test_stale_job_is_removed(assigned, ordering, store, status) -> None:
    assigned.assign(1002, "Kadıköy")
    ordering.error = REFUSED
    ordering.status = status

    with pytest.raises(Conflict, match="Its job was removed"):
        assigned.pick_up("C01", 1001)

    assert 1001 not in store.jobs
    assert store.couriers["C01"].current_order_id == 1002


@pytest.mark.parametrize(
    "error",
    [REFUSED, GatewayRefused("Ordering", 404, "Unknown."), GatewayUnavailable("Ordering")],
)
def test_failed_pick_up_changes_nothing(assigned, ordering, store, error) -> None:
    ordering.status = OrderStatus.ACCEPTED
    ordering.error = error

    with pytest.raises(type(error)):
        assigned.pick_up("C01", 1001)

    assert store.jobs[1001].status is JobStatus.ASSIGNED
    assert store.couriers["C01"].current_order_id == 1001


def test_job_changed_during_the_call_is_not_overwritten(
    assigned, ordering, store
) -> None:
    ordering.mark_picked_up = lambda order_id: store.jobs.pop(order_id)

    with pytest.raises(JobStatusConflict):
        assigned.pick_up("C01", 1001)
    assert 1001 not in store.jobs


def test_current_job_calls_ordering_only_with_a_job(desk, ordering) -> None:
    desk.go_online("C01")
    assert desk.current_job("C01") is None
    assert ordering.calls == []

    desk.assign(1001, "Kadıköy")
    view = desk.current_job("C01")

    assert view is not None and view.job.order_id == 1001
    assert ordering.calls == ["job"]
