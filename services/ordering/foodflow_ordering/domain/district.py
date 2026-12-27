from collections.abc import Mapping
from dataclasses import dataclass
from decimal import Decimal
from math import ceil, isfinite
from types import MappingProxyType

from .money import Money


@dataclass(frozen=True)
class District:
    name: str
    distances: Mapping[str, Decimal]
    same_district_km: Decimal

    def __post_init__(self) -> None:
        for km in (self.same_district_km, *self.distances.values()):
            if not isfinite(km) or km < 0:
                raise ValueError("Distance must be finite and non-negative.")
        object.__setattr__(self, "distances", MappingProxyType(dict(self.distances)))

    def distance_to(self, destination: str) -> Decimal:
        if destination == self.name:
            return self.same_district_km
        try:
            return self.distances[destination]
        except KeyError:
            raise ValueError(f"Unknown district: {destination}.") from None

    def delivery_fee_to(self, destination: str) -> Money:
        started_km = ceil(self.distance_to(destination))
        return Money(Decimal("15.00") + Decimal("7.00") * started_km)
