from datetime import datetime
from decimal import Decimal

import pytest

from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.errors import GatewayUnavailable, NotFound
from foodflow_ordering.domain.money import Money

from .fakes import FakeCatalogGateway, FakeDeliveryGateway

AT = datetime(2026, 11, 20, 21, 30)


@pytest.fixture
def menu() -> Menu:
    restaurant = RestaurantRef("R01", "Kebapçı Mehmet", "Kadıköy")
    listing = Listing(restaurant, "Kebap", True, Money(Decimal("150.00")))
    ayran = Item("R01-04", "Ayran", Money(Decimal("25.00")), False)
    return Menu(listing, {"Drinks": [ayran]})


def test_menu_finds_items_by_id(menu: Menu) -> None:
    assert menu.require_item("R01-04").name == "Ayran"
    with pytest.raises(NotFound, match="Item not found."):
        menu.require_item("R01-99")


def test_money_rounds_adds_and_multiplies() -> None:
    assert Money(Decimal("10")) + Money(Decimal("2.50")) == Money(Decimal("12.50"))
    assert Money(Decimal("2.50")) * 3 == Money(Decimal("7.50"))
    with pytest.raises(ValueError):
        Money(Decimal("-1"))
    with pytest.raises(ValueError):
        Money(Decimal("1E+27"))


def test_fake_catalog_serves_and_filters_menus(menu: Menu) -> None:
    catalog = FakeCatalogGateway({"R01": menu})

    assert catalog.restaurants(None, None) == [menu.listing]
    assert catalog.restaurants("kebap", "KADIKÖY") == [menu.listing]
    assert catalog.restaurants("Pizza", None) == []
    assert catalog.restaurants(None, "Üsküdar") == []
    assert catalog.menu("R01") is menu
    assert catalog.is_open("R01", AT)
    assert catalog.opening_checks == [("R01", AT)]
    with pytest.raises(NotFound):
        catalog.menu("R99")


def test_fake_catalog_lists_restaurants_in_id_order(menu: Menu) -> None:
    pizza = RestaurantRef("R02", "Pizza Roma", "Beşiktaş")
    other = Menu(Listing(pizza, "Italian", True, Money(Decimal("200.00"))), {})
    catalog = FakeCatalogGateway({"R02": other, "R01": menu})

    assert catalog.restaurants(None, None) == [menu.listing, other.listing]


def test_fake_catalog_can_be_down(menu: Menu) -> None:
    catalog = FakeCatalogGateway({"R01": menu}, down=True)

    for call in (
        lambda: catalog.restaurants(None, None),
        lambda: catalog.menu("R01"),
        lambda: catalog.is_open("R01", AT),
    ):
        with pytest.raises(GatewayUnavailable) as error:
            call()
        assert error.value.service == "Catalog"


def test_fake_delivery_repeats_the_first_assignment() -> None:
    delivery = FakeDeliveryGateway("C01")
    assert delivery.assign(1001, "Kadıköy") == "C01"

    delivery.courier_id = None
    assert delivery.assign(1001, "Kadıköy") == "C01"
    assert delivery.assign(1002, "Kadıköy") is None
    assert delivery.courier_for(1001) == "C01"
    assert delivery.courier_for(1002) is None
    with pytest.raises(NotFound, match="Order not found."):
        delivery.courier_for(1003)


def test_fake_delivery_can_be_down() -> None:
    delivery = FakeDeliveryGateway("C01", down=True)

    with pytest.raises(GatewayUnavailable):
        delivery.assign(1001, "Kadıköy")
    with pytest.raises(GatewayUnavailable):
        delivery.courier_for(1001)
    assert delivery.assignments == {}
    assert delivery.calls == [("assign", 1001), ("courier_for", 1001)]
