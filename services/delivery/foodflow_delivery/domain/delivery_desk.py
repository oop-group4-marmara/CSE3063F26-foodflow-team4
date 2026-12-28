import re
from collections.abc import Callable
from dataclasses import replace

from .clock import Clock
from .courier import Courier
from .dispatcher import Dispatcher
from .district_map import DistrictMap
from .errors import Conflict, GatewayRefused, InvalidRequest, NotFound
from .gateways import OrderingGateway
from .job import Job, JobStatus, JobView
from .order_info import OrderInfo, OrderStatus
from .repositories import UnitOfWork
from .waiting import AssignmentResult, WaitingEntry

_COURIER_ID = re.compile(r"C[0-9]{2}")


# GRASP Controller: the one entry point of the Delivery domain.
# Ordering is never called inside a unit of work.
class DeliveryDesk:
    def __init__(
        self,
        uow_factory: Callable[[], UnitOfWork],
        ordering: OrderingGateway,
        dispatcher: Dispatcher,
        districts: DistrictMap,
        clock: Clock,
    ) -> None:
        self._uow_factory = uow_factory
        self._ordering = ordering
        self._dispatcher = dispatcher
        self._districts = districts
        self._clock = clock

    def login(self, id: str, pin: str) -> Courier:
        with self._uow_factory() as uow:
            courier = self._require_courier(uow, id)
            if not courier.verify_pin(pin):
                raise InvalidRequest("Wrong PIN.")
            return courier

    def go_online(self, id: str) -> Courier:
        with self._uow_factory() as uow:
            courier = self._require_courier(uow, id)
            courier.go_online()
            self._offer_waiting_order(uow, courier)
            uow.couriers.save(courier)
            uow.commit()
            return courier

    def go_offline(self, id: str) -> Courier:
        with self._uow_factory() as uow:
            courier = self._require_courier(uow, id)
            courier.go_offline()
            uow.couriers.save(courier)
            uow.commit()
            return courier

    def current_job(self, id: str) -> JobView | None:
        with self._uow_factory() as uow:
            courier = self._require_courier(uow, id)
            job = uow.jobs.get_active_for_courier(courier.courier_id)
        if job is None:
            return None
        return JobView(job, self._ordering.job_details(job.order_id))

    def assign(self, order_id: int, restaurant_district: str) -> AssignmentResult:
        self._check_order_id(order_id)
        if not self._districts.knows(restaurant_district):
            raise InvalidRequest(f"Unknown district: {restaurant_district}.")
        with self._uow_factory() as uow:
            job = uow.jobs.get_by_order(order_id)
            if job is not None:  # a retry gets the stored result
                return AssignmentResult(order_id, job.courier_id)
            if uow.waiting.contains(order_id):
                return AssignmentResult(order_id, None)

            courier = self._dispatcher.choose_courier(
                uow.couriers.find_available(), restaurant_district
            )
            if courier is None:
                uow.waiting.enqueue(
                    WaitingEntry(order_id, restaurant_district, self._clock.now())
                )
            else:
                self._create_job(uow, courier, order_id, restaurant_district)
                uow.couriers.save(courier)
            uow.commit()
            return AssignmentResult(
                order_id, None if courier is None else courier.courier_id
            )

    def assignment_for(self, order_id: int) -> AssignmentResult:
        self._check_order_id(order_id)
        with self._uow_factory() as uow:
            job = uow.jobs.get_by_order(order_id)
            if job is not None:
                return AssignmentResult(order_id, job.courier_id)
            if uow.waiting.contains(order_id):
                return AssignmentResult(order_id, None)
        raise NotFound(f"Order #{order_id} is unknown.")

    def pick_up(self, id: str, order_id: int) -> Job:
        self._check_order_id(order_id)
        with self._uow_factory() as uow:
            courier = self._require_courier(uow, id)
            job = self._require_own_job(uow, courier, order_id)
        if job.has_reached(JobStatus.PICKED_UP):
            return job

        # The transition on a copy checks the state before Ordering is called.
        picked_up = replace(job)
        picked_up.pick_up(self._clock.now())
        try:
            self._ordering.mark_picked_up(order_id)
        except GatewayRefused as refusal:
            self._confirm_replayed(order_id, OrderStatus.PICKED_UP, refusal)

        with self._uow_factory() as uow:
            uow.jobs.save(picked_up, job.status)
            uow.commit()
        return picked_up

    def deliver(self, id: str, order_id: int) -> Job:
        self._check_order_id(order_id)
        with self._uow_factory() as uow:
            courier = self._require_courier(uow, id)
            job = self._require_own_job(uow, courier, order_id)
        if job.has_reached(JobStatus.DELIVERED):
            return job

        delivered = replace(job)
        delivered.deliver(self._clock.now())
        try:
            district = self._ordering.mark_delivered(order_id)
        except GatewayRefused as refusal:
            info = self._confirm_replayed(order_id, OrderStatus.DELIVERED, refusal)
            district = info.delivery_district

        with self._uow_factory() as uow:
            uow.jobs.save(delivered, job.status)
            courier = self._require_courier(uow, id)
            courier.finish_job(order_id, district)
            self._offer_waiting_order(uow, courier)
            uow.couriers.save(courier)
            uow.commit()
        return delivered

    def _offer_waiting_order(self, uow: UnitOfWork, courier: Courier) -> Job | None:
        entry = self._dispatcher.choose_waiting(uow.waiting.list_oldest_first())
        if entry is None:
            return None
        job = self._create_job(
            uow, courier, entry.order_id, entry.restaurant_district
        )
        uow.waiting.remove(entry.order_id)
        return job

    # GRASP Creator: the desk holds the data a Job is made from.
    def _create_job(
        self,
        uow: UnitOfWork,
        courier: Courier,
        order_id: int,
        restaurant_district: str,
    ) -> Job:
        courier.take_job(order_id)
        job = Job(
            order_id,
            courier.courier_id,
            restaurant_district,
            JobStatus.ASSIGNED,
            self._clock.now(),
        )
        uow.jobs.add(job)
        return job

    def _confirm_replayed(
        self, order_id: int, expected: OrderStatus, refusal: GatewayRefused
    ) -> OrderInfo:
        """Settle a 409: return the order if the first call did succeed."""
        if refusal.status_code != 409:
            raise refusal
        info = self._ordering.job_details(order_id)
        if info.order_status is expected:
            return info
        if expected is OrderStatus.PICKED_UP and info.is_stale:
            self._drop_stale_job(order_id)
            raise Conflict(
                f"Order #{order_id} was {info.order_status.lower()}. "
                "Its job was removed."
            )
        raise refusal

    def _drop_stale_job(self, order_id: int) -> None:
        with self._uow_factory() as uow:
            job = uow.jobs.get_by_order(order_id)
            if job is None:
                return
            job.ensure_unstarted()
            courier = self._require_courier(uow, job.courier_id)
            uow.jobs.delete(order_id)
            courier.release_job(order_id)
            self._offer_waiting_order(uow, courier)
            uow.couriers.save(courier)
            uow.commit()

    def _require_courier(self, uow: UnitOfWork, id: str) -> Courier:
        if not _COURIER_ID.fullmatch(id):
            raise InvalidRequest(f"Invalid courier ID: {id}.")
        courier = uow.couriers.get(id)
        if courier is None:
            raise NotFound(f"Courier {id} is unknown.")
        return courier

    def _require_own_job(
        self, uow: UnitOfWork, courier: Courier, order_id: int
    ) -> Job:
        job = uow.jobs.get_by_order(order_id)
        if job is None:
            if uow.waiting.contains(order_id):
                raise Conflict(f"Order #{order_id} is still waiting for a courier.")
            raise NotFound(f"Order #{order_id} is unknown.")
        if not job.belongs_to(courier.courier_id):
            raise Conflict(f"Order #{order_id} is assigned to {job.courier_id}.")
        return job

    @staticmethod
    def _check_order_id(order_id: int) -> None:
        if order_id <= 0:
            raise InvalidRequest("The order number must be positive.")
