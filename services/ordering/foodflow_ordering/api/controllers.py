from collections import defaultdict
from collections.abc import Callable, Iterator
from contextlib import contextmanager
from threading import Lock

from ..domain.clock import Clock
from ..domain.gateways import CatalogGateway, DeliveryGateway
from ..domain.order_actions import OrderActions
from ..domain.repositories import UnitOfWork
from ..domain.shopping import Shopping


class Controllers:
    """Give each request its own domain controller, and commit when it succeeds.

    The database is locked only while a change is saved, so a slow Catalog or
    Delivery never makes other requests wait.
    """

    def __init__(
        self,
        open_unit_of_work: Callable[..., UnitOfWork],
        catalog: CatalogGateway,
        delivery: DeliveryGateway,
        clock: Clock,
    ) -> None:
        self._open = open_unit_of_work
        self._catalog = catalog
        self._delivery = delivery
        self._clock = clock
        self._customer_locks: defaultdict[int, Lock] = defaultdict(Lock)

    @contextmanager
    def read_shopping(self) -> Iterator[Shopping]:
        with self._open(read_only=True) as uow:
            yield self._shopping(uow)

    @contextmanager
    def registration(self) -> Iterator[Shopping]:
        # Locked from the start, so that one e-mail cannot be registered twice.
        with self._open() as uow:
            yield self._shopping(uow)
            uow.commit()

    @contextmanager
    def edit_shopping(self, customer_id: int) -> Iterator[Shopping]:
        # One change at a time for each customer: a cart cannot be ordered twice.
        with self._customer_locks[customer_id], self._open(lock_on_save=True) as uow:
            yield self._shopping(uow)
            uow.commit()

    @contextmanager
    def read_orders(self) -> Iterator[OrderActions]:
        with self._open(read_only=True) as uow:
            yield self._order_actions(uow)

    @contextmanager
    def edit_orders(self) -> Iterator[OrderActions]:
        # OrderRepository.save refuses an order that changed in the meantime (BR-14).
        with self._open(lock_on_save=True) as uow:
            yield self._order_actions(uow)
            uow.commit()

    def _shopping(self, uow: UnitOfWork) -> Shopping:
        return Shopping(
            uow.customers, uow.orders, uow.districts, self._catalog, self._clock
        )

    def _order_actions(self, uow: UnitOfWork) -> OrderActions:
        return OrderActions(uow.customers, uow.orders, self._delivery, self._clock)
