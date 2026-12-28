from dataclasses import dataclass

from .errors import Conflict


# GRASP Information Expert (BR-16): Courier knows whether it is free.
@dataclass
class Courier:
    courier_id: str
    name: str
    pin: str
    district: str
    online: bool = False
    current_order_id: int | None = None

    def __post_init__(self) -> None:
        for field_name in ("courier_id", "name", "pin", "district"):
            text = getattr(self, field_name)
            if not isinstance(text, str) or not text.strip():
                raise ValueError(f"{field_name} must not be blank.")

    @property
    def is_available(self) -> bool:
        return self.online and not self.has_job

    @property
    def has_job(self) -> bool:
        return self.current_order_id is not None

    def verify_pin(self, pin: str) -> bool:
        return self.pin == pin

    def go_online(self) -> None:
        if self.online:
            raise Conflict(f"Courier {self.courier_id} is already online.")
        self.online = True

    def go_offline(self) -> None:
        if not self.online:
            raise Conflict(f"Courier {self.courier_id} is already offline.")
        if self.has_job:
            raise Conflict(
                f"Courier {self.courier_id} cannot go offline with order "
                f"#{self.current_order_id}."
            )
        self.online = False

    def take_job(self, order_id: int) -> None:
        if not self.is_available:
            raise Conflict(f"Courier {self.courier_id} is not free.")
        self.current_order_id = order_id

    def finish_job(self, order_id: int, delivery_district: str) -> None:
        self.release_job(order_id)
        self.district = delivery_district  # BR-15

    def release_job(self, order_id: int) -> None:
        if self.current_order_id != order_id:
            raise Conflict(
                f"Courier {self.courier_id} does not hold order #{order_id}."
            )
        self.current_order_id = None
