from typing import Protocol

from .order_info import OrderInfo


class OrderingGateway(Protocol):
    def mark_picked_up(self, order_id: int) -> None: ...

    def mark_delivered(self, order_id: int) -> str: ...

    def job_details(self, order_id: int) -> OrderInfo: ...
