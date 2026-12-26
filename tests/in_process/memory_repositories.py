"""Detached reads keep unsaved changes, including refused operations, out of storage."""

from __future__ import annotations

from copy import deepcopy
from dataclasses import dataclass, field

from foodflow_catalog.domain.errors import NotFound as CatalogNotFound
from foodflow_catalog.domain.restaurant import Restaurant
from foodflow_delivery.domain.courier import Courier
from foodflow_delivery.domain.district_map import DistrictMap
from foodflow_delivery.domain.errors import Conflict
from foodflow_delivery.domain.job import Job, JobStatus, JobStatusConflict
from foodflow_delivery.domain.waiting import WaitingEntry
from foodflow_ordering.domain.customer import Customer
from foodflow_ordering.domain.district import District
from foodflow_ordering.domain.errors import NotFound
from foodflow_ordering.domain.order import Order
from foodflow_ordering.domain.order_status import OrderStatus, OrderStatusConflict


class MemoryRestaurants:
    def __init__(self) -> None:
        self._rows: dict[str, Restaurant] = {}

    def all(self) -> list[Restaurant]:
        return [self.get(key) for key in sorted(self._rows)]

    def get(self, id: str) -> Restaurant:
        if id not in self._rows:
            raise CatalogNotFound("Restaurant")
        return deepcopy(self._rows[id])

    def save(self, restaurant: Restaurant) -> None:
        self._rows[restaurant.restaurant_id] = deepcopy(restaurant)


class MemoryCustomers:
    def __init__(self) -> None:
        self._rows: dict[int, Customer] = {}

    def get(self, id: int) -> Customer:
        if id not in self._rows:
            raise NotFound("Customer")
        return deepcopy(self._rows[id])

    def find_by_email(self, email: str) -> Customer | None:
        for customer in self._rows.values():
            if customer.email == email:
                return deepcopy(customer)
        return None

    def save(self, customer: Customer) -> Customer:
        if customer.customer_id is None:
            customer.customer_id = len(self._rows) + 1
        self._rows[customer.customer_id] = deepcopy(customer)
        return customer


class MemoryOrders:
    def __init__(self, customers: MemoryCustomers) -> None:
        self._customers = customers
        self._rows: dict[int, Order] = {}

    def get(self, id: int) -> Order:
        if id not in self._rows:
            raise NotFound("Order")
        return deepcopy(self._rows[id])

    def by_customer(self, id: int) -> list[Order]:
        return [deepcopy(o) for o in self._rows.values() if o.customer_id == id]

    def by_restaurant(self, id: str, status: OrderStatus | None) -> list[Order]:
        return [
            deepcopy(o)
            for o in self._rows.values()
            if o.restaurant.restaurant_id == id
            and (status is None or o.status == status)
        ]

    def insert_and_clear_cart(self, order: Order) -> Order:
        customer = self._customers.get(order.customer_id)
        customer.cart.clear()
        order.order_id = len(self._rows) + 1
        stored = deepcopy(order)
        self._customers.save(customer)
        self._rows[order.order_id] = stored
        return order

    def save(self, order: Order, expected_status: OrderStatus) -> None:
        if order.order_id is None:
            raise NotFound("Order")
        stored = self._rows.get(order.order_id)
        if stored is None or stored.status != expected_status:
            raise OrderStatusConflict(order.order_id, expected_status)
        self._rows[order.order_id] = deepcopy(order)


@dataclass
class MemoryDistricts:
    districts: dict[str, District]

    def get(self, name: str) -> District:
        if name not in self.districts:
            raise NotFound("District")
        return self.districts[name]


@dataclass
class MemoryDeliveryDistricts:
    districts: DistrictMap

    def load_map(self) -> DistrictMap:
        return self.districts


class MemoryCouriers:
    def __init__(self) -> None:
        self._rows: dict[str, Courier] = {}

    def add(self, courier: Courier) -> None:
        if courier.courier_id in self._rows:
            raise Conflict("Courier already exists.")
        self.save(courier)

    def get(self, id: str) -> Courier | None:
        return deepcopy(self._rows.get(id))

    def find_available(self) -> list[Courier]:
        return [deepcopy(c) for c in self._rows.values() if c.is_available]

    def save(self, courier: Courier) -> None:
        self._rows[courier.courier_id] = deepcopy(courier)


class MemoryJobs:
    def __init__(self) -> None:
        self._rows: dict[int, Job] = {}

    def add(self, job: Job) -> None:
        if job.order_id in self._rows:
            raise Conflict("Job already exists.")
        self._rows[job.order_id] = deepcopy(job)

    def get_by_order(self, order_id: int) -> Job | None:
        return deepcopy(self._rows.get(order_id))

    def get_active_for_courier(self, id: str) -> Job | None:
        for job in self._rows.values():
            if job.courier_id == id and job.status != JobStatus.DELIVERED:
                return deepcopy(job)
        return None

    def save(self, job: Job, expected_status: JobStatus) -> None:
        stored = self._rows.get(job.order_id)
        if stored is None or stored.status != expected_status:
            raise JobStatusConflict(job.order_id, expected_status)
        self._rows[job.order_id] = deepcopy(job)

    def delete(self, order_id: int) -> None:
        self._rows.pop(order_id, None)


class MemoryWaitingQueue:
    def __init__(self) -> None:
        self._rows: dict[int, WaitingEntry] = {}

    def enqueue(self, entry: WaitingEntry) -> None:
        self._rows.setdefault(entry.order_id, entry)

    def list_oldest_first(self) -> list[WaitingEntry]:
        # Insertion order also works when every request has the same timestamp.
        return list(self._rows.values())

    def contains(self, order_id: int) -> bool:
        return order_id in self._rows

    def remove(self, order_id: int) -> None:
        self._rows.pop(order_id, None)


@dataclass
class DeliveryStore:
    couriers: MemoryCouriers = field(default_factory=MemoryCouriers)
    jobs: MemoryJobs = field(default_factory=MemoryJobs)
    waiting: MemoryWaitingQueue = field(default_factory=MemoryWaitingQueue)

    def unit_of_work(self) -> MemoryUnitOfWork:
        return MemoryUnitOfWork(self)


class MemoryUnitOfWork:
    """Only commit publishes the three repositories to the next unit of work."""

    def __init__(self, store: DeliveryStore) -> None:
        self._store = store

    def __enter__(self) -> MemoryUnitOfWork:
        self._load()
        return self

    def __exit__(self, *exc_info: object) -> None:
        self.rollback()

    def _load(self) -> None:
        snapshot = deepcopy(self._store)
        self.couriers = snapshot.couriers
        self.jobs = snapshot.jobs
        self.waiting = snapshot.waiting

    def commit(self) -> None:
        self._store.couriers, self._store.jobs, self._store.waiting = deepcopy(
            (self.couriers, self.jobs, self.waiting)
        )

    def rollback(self) -> None:
        self._load()
