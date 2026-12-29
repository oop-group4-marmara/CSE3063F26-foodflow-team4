"""Request and response shapes of docs/api/delivery.md. They are never stored."""

from __future__ import annotations

from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field, StrictInt
from pydantic.alias_generators import to_camel

from ..domain.courier import Courier
from ..domain.job import Job, JobStatus, JobView
from ..domain.order_info import OrderInfo, OrderStatus
from ..domain.waiting import AssignmentResult

# SQLite cannot hold a larger integer. The domain refuses zero and below.
MAX_ORDER_ID = 2**63 - 1


class CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class LoginIn(CamelModel):
    courier_id: str
    pin: str


class AssignmentIn(CamelModel):
    order_id: StrictInt = Field(le=MAX_ORDER_ID)
    restaurant_district: str


class AddressOut(CamelModel):
    district: str
    street: str


class RestaurantRefOut(CamelModel):
    restaurant_id: str
    name: str
    district: str


class OrderInfoOut(CamelModel):
    restaurant: RestaurantRefOut
    delivery_address: AddressOut
    order_status: OrderStatus

    @classmethod
    def from_domain(cls, info: OrderInfo) -> OrderInfoOut:
        return cls(
            restaurant=RestaurantRefOut(
                restaurant_id=info.restaurant_id,
                name=info.restaurant_name,
                district=info.restaurant_district,
            ),
            delivery_address=AddressOut(
                district=info.delivery_district, street=info.delivery_street
            ),
            order_status=info.order_status,
        )


class CourierOut(CamelModel):
    """A courier without the PIN."""

    courier_id: str
    name: str
    online: bool
    district: str
    current_order_id: int | None

    @classmethod
    def from_domain(cls, courier: Courier) -> CourierOut:
        return cls(
            courier_id=courier.courier_id,
            name=courier.name,
            online=courier.online,
            district=courier.district,
            current_order_id=courier.current_order_id,
        )


class JobOut(CamelModel):
    order_id: int
    courier_id: str
    restaurant_district: str
    status: JobStatus
    assigned_at: datetime
    picked_up_at: datetime | None
    delivered_at: datetime | None

    @classmethod
    def from_domain(cls, job: Job) -> JobOut:
        return cls(
            order_id=job.order_id,
            courier_id=job.courier_id,
            restaurant_district=job.restaurant_district,
            status=job.status,
            assigned_at=job.assigned_at,
            picked_up_at=job.picked_up_at,
            delivered_at=job.delivered_at,
        )


class JobViewOut(JobOut):
    order: OrderInfoOut

    @classmethod
    def from_view(cls, view: JobView) -> JobViewOut:
        return cls(
            **JobOut.from_domain(view.job).model_dump(),
            order=OrderInfoOut.from_domain(view.order),
        )


class CurrentJobOut(CamelModel):
    job: JobViewOut | None

    @classmethod
    def from_domain(cls, view: JobView | None) -> CurrentJobOut:
        return cls(job=None if view is None else JobViewOut.from_view(view))


class AssignmentOut(CamelModel):
    order_id: int
    courier_id: str | None

    @classmethod
    def from_domain(cls, result: AssignmentResult) -> AssignmentOut:
        return cls(order_id=result.order_id, courier_id=result.courier_id)


class ErrorOut(CamelModel):
    detail: str
