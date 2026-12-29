from typing import Protocol, Self

from .customer import Customer
from .district import District
from .order import Order
from .order_status import OrderStatus


class CustomerRepository(Protocol):
    def get(self, id: int) -> Customer: ...

    def find_by_email(self, email: str) -> Customer | None: ...

    def save(self, customer: Customer) -> Customer: ...


class OrderRepository(Protocol):
    def get(self, id: int) -> Order: ...

    def by_customer(self, id: int) -> list[Order]: ...

    def by_restaurant(self, id: str, status: OrderStatus | None) -> list[Order]: ...

    def insert_and_clear_cart(self, order: Order) -> Order: ...

    def save(self, order: Order, expected_status: OrderStatus) -> None: ...


class DistrictRepository(Protocol):
    def get(self, name: str) -> District: ...


class UnitOfWork(Protocol):
    customers: CustomerRepository
    orders: OrderRepository
    districts: DistrictRepository

    def __enter__(self) -> Self: ...

    def __exit__(self, *exc_info: object) -> None: ...

    def commit(self) -> None: ...

    def rollback(self) -> None: ...
