from .courier import Courier
from .district_map import DistrictMap
from .waiting import WaitingEntry


# GRASP Pure Fabrication (BR-15): needs couriers and distances, belongs to neither.
class Dispatcher:
    def __init__(self, districts: DistrictMap) -> None:
        self._districts = districts

    def choose_courier(
        self, candidates: list[Courier], restaurant_district: str
    ) -> Courier | None:
        return min(
            (courier for courier in candidates if courier.is_available),
            key=lambda courier: (
                self._districts.distance_km(courier.district, restaurant_district),
                courier.courier_id,
            ),
            default=None,
        )

    def choose_waiting(self, queue: list[WaitingEntry]) -> WaitingEntry | None:
        # min keeps the queue's own order when two times are equal.
        return min(queue, key=lambda entry: entry.queued_at, default=None)
