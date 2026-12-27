from typing import Protocol

from .restaurant import Restaurant


class RestaurantRepository(Protocol):
    def all(self) -> list[Restaurant]: ...

    def get(self, id: str) -> Restaurant: ...

    def save(self, restaurant: Restaurant) -> None: ...
