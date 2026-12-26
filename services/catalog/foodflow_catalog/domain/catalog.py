from copy import deepcopy
from datetime import datetime

from .clock import Clock
from .errors import LoginRefused, NotFound
from .menu_item import MenuItem
from .money import Money
from .repositories import RestaurantRepository
from .restaurant import Restaurant


class Catalog:
    def __init__(self, restaurants: RestaurantRepository, clock: Clock) -> None:
        self._restaurants = restaurants
        self._clock = clock

    def restaurants(
        self, cuisine: str | None, district: str | None
    ) -> list[tuple[Restaurant, bool]]:
        now = self._clock.now()
        return [
            (restaurant, restaurant.is_open(now))
            for restaurant in self._restaurants.all()
            if restaurant.matches(cuisine, district)
        ]

    def menu(self, id: str) -> tuple[Restaurant, bool]:
        restaurant = self._restaurants.get(id)
        return restaurant, restaurant.is_open(self._clock.now())

    def is_open(self, id: str, at: datetime | None) -> bool:
        return self._restaurants.get(id).is_open(self._clock.now() if at is None else at)

    def login(self, id: str, pin: str) -> Restaurant:
        """Refuse a wrong ID and a wrong PIN alike so the reply reveals neither."""
        try:
            restaurant = self._restaurants.get(id.strip())
        except NotFound:
            raise LoginRefused() from None
        if not restaurant.check_pin(pin):
            raise LoginRefused()
        return restaurant

    def add_item(
        self, id: str, owner_id: str, name: str, category: str, price: Money
    ) -> MenuItem:
        restaurant = self._for_owner(id, owner_id)
        item = restaurant.add_item(name, category, price)
        self._restaurants.save(restaurant)
        return item

    def change_item(
        self,
        id: str,
        owner_id: str,
        item_id: str,
        price: Money | None,
        available: bool | None,
    ) -> MenuItem:
        if price is None and available is None:
            raise ValueError("Enter a price or an availability to change.")
        restaurant = self._for_owner(id, owner_id)
        item = restaurant.item(item_id)
        if price is not None:
            item.change_price(price)
        if available is not None:
            item.set_available(available)
        self._restaurants.save(restaurant)
        return item

    def _for_owner(self, id: str, owner_id: str) -> Restaurant:
        if id != owner_id:
            raise NotFound("Restaurant")
        # Edit a copy so that a failed save leaves the stored restaurant unchanged.
        return deepcopy(self._restaurants.get(id))
