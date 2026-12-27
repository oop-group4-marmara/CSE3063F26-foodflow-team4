from copy import deepcopy
from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal

from .cart import Cart
from .catalog_types import Listing, Menu
from .clock import Clock
from .customer import Address, Customer, normalize_email
from .errors import Conflict, NotFound
from .gateways import CatalogGateway
from .money import Money
from .order import Order
from .repositories import CustomerRepository, DistrictRepository, OrderRepository


@dataclass
class Shopping:
    customers: CustomerRepository
    orders: OrderRepository
    districts: DistrictRepository
    catalog: CatalogGateway
    clock: Clock

    def register(self, name: str, email: str, address: Address) -> Customer:
        customer = Customer(None, name, email, address)
        try:
            self.districts.get(address.district)
        except NotFound:
            raise ValueError(f"Unknown district: {address.district}.") from None
        if self.customers.find_by_email(customer.email) is not None:
            raise Conflict("This e-mail is already registered. Log in instead.")
        return self.customers.save(customer)

    def login(self, email: str) -> Customer:
        customer = self.customers.find_by_email(normalize_email(email))
        if customer is None:
            raise NotFound("Customer")
        return customer

    def restaurants(
        self, id: int, cuisine: str | None, district: str | None
    ) -> list[tuple[Listing, Money]]:
        address = self.customers.get(id).address
        return [
            (listing, self._fee(listing.restaurant.district, address))
            for listing in self.catalog.restaurants(cuisine, district)
        ]

    def menu(self, id: int, restaurant_id: str) -> tuple[Menu, Money]:
        address = self.customers.get(id).address
        menu = self.catalog.menu(restaurant_id)
        return menu, self._fee(menu.listing.restaurant.district, address)

    def cart(self, id: int) -> tuple[Cart, Money]:
        customer = self._for_edit(id)
        cart = customer.cart
        if cart.restaurant_id is None:
            return cart, Money(Decimal("0.00"))
        menu = self.catalog.menu(cart.restaurant_id)
        cart.refresh(menu)
        return cart, self._fee(menu.listing.restaurant.district, customer.address)

    def add_item(
        self, id: int, restaurant_id: str, item_id: str, quantity: int
    ) -> tuple[Cart, Money]:
        customer = self._for_edit(id)
        menu = self._open_menu(restaurant_id, self.clock.now())
        customer.cart.add_item(menu, item_id, quantity)
        customer.cart.refresh(menu)
        fee = self._fee(menu.listing.restaurant.district, customer.address)
        self.customers.save(customer)
        return customer.cart, fee

    def change_quantity(self, id: int, item_id: str, quantity: int) -> None:
        customer = self._for_edit(id)
        customer.cart.change_quantity(item_id, quantity)
        self.customers.save(customer)

    def remove_item(self, id: int, item_id: str) -> None:
        customer = self._for_edit(id)
        customer.cart.remove_item(item_id)
        self.customers.save(customer)

    def clear_cart(self, id: int) -> None:
        customer = self._for_edit(id)
        customer.cart.clear()
        self.customers.save(customer)

    def place_order(self, id: int) -> Order:
        customer = self._for_edit(id)
        if customer.cart.restaurant_id is None:
            raise Conflict("Add an item to the cart first.")
        at = self.clock.now()
        menu = self._open_menu(customer.cart.restaurant_id, at)
        fee = self._fee(menu.listing.restaurant.district, customer.address)
        return self.orders.insert_and_clear_cart(customer.place_order(menu, fee, at))

    def _for_edit(self, id: int) -> Customer:
        # Edit a copy so that a refusal or a failed save leaves the stored cart unchanged.
        return deepcopy(self.customers.get(id))

    def _open_menu(self, restaurant_id: str, at: datetime) -> Menu:
        if not self.catalog.is_open(restaurant_id, at):
            raise Conflict("The restaurant is closed.")
        return self.catalog.menu(restaurant_id)

    def _fee(self, origin: str, address: Address) -> Money:
        return self.districts.get(origin).delivery_fee_to(address.district)
