from decimal import Decimal

from .errors import InvalidRequest


class DistrictMap:
    """Symmetric road distances between districts."""

    def __init__(
        self, distances: dict[frozenset[str], Decimal], same_district_km: Decimal
    ) -> None:
        self._distances = dict(distances)
        self._same_district_km = same_district_km
        self._districts = frozenset().union(*self._distances)

    def knows(self, district: str) -> bool:
        return district in self._districts

    def distance_km(self, a: str, b: str) -> Decimal:
        if self.knows(a) and a == b:
            return self._same_district_km
        try:
            return self._distances[frozenset((a, b))]
        except KeyError:
            raise InvalidRequest(f"No distance between {a} and {b}.") from None
