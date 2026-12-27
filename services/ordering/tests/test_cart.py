from copy import deepcopy
from dataclasses import replace
from decimal import Decimal

import pytest

from foodflow_ordering.domain.cart import Cart, CartLine
from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.customer import Address, Customer
from foodflow_ordering.domain.errors import Conflict, NotFound
from foodflow_ordering.domain.money import Money


def money(amount: str) -> Money:
    return Money(Decimal(amount))


def menu_of(restaurant_id: str) -> Menu:
    restaurant = RestaurantRef(restaurant_id, "Kebapçı Mehmet", "Kadıköy")
    return Menu(
        Listing(restaurant, "Turkish", True, money("150")),
        {
            "Main": [Item("A", "Kebap", money("100"), True)],
            "Drink": [
                Item("B", "Ayran", money("25.50"), True),
                Item("C", "Şalgam", money("45"), False),
            ],
        },
    )


@pytest.fixture
def menu() -> Menu:
    return menu_of("R01")


@pytest.fixture
def cart(menu: Menu) -> Cart:
    cart = Cart()
    cart.add_item(menu, "A", 1)
    cart.add_item(menu, "B", 18)
    return cart


@pytest.mark.parametrize("quantity", [1, 20])
def test_adds_an_item(menu: Menu, quantity: int) -> None:
    cart = Cart()
    cart.add_item(menu, "A", quantity)
    assert cart == Cart("R01", [CartLine(menu.require_item("A"), quantity)])


def test_repeated_items_share_one_line_at_the_current_price(cart: Cart, menu: Menu) -> None:
    menu.categories["Drink"][0] = replace(menu.require_item("B"), price=money("30"))
    cart.add_item(menu, "B", 2)
    assert [(line.item.item_id, line.quantity) for line in cart.lines] == [("A", 1), ("B", 20)]
    assert cart.lines[1].item.price == money("30")


@pytest.mark.parametrize(
    ("restaurant_id", "item_id", "quantity", "error"),
    [
        ("R01", "A", 0, ValueError),
        ("R01", "A", 21, ValueError),
        ("R01", "A", -1, ValueError),
        ("R01", "A", True, ValueError),
        ("R01", "B", 3, ValueError),
        ("R01", "C", 1, Conflict),
        ("R01", "Z", 1, NotFound),
        ("R02", "A", 1, Conflict),
    ],
)
def test_a_refused_item_leaves_the_cart_unchanged(
    cart: Cart, restaurant_id: str, item_id: str, quantity: int, error: type[Exception]
) -> None:
    before = deepcopy(cart)
    with pytest.raises(error):
        cart.add_item(menu_of(restaurant_id), item_id, quantity)
    assert cart == before


def test_a_refused_first_item_leaves_the_cart_empty(menu: Menu) -> None:
    cart = Cart()
    with pytest.raises(Conflict, match="Şalgam is unavailable"):
        cart.add_item(menu, "C", 1)
    with pytest.raises(ValueError):
        cart.add_item(menu, "A", 21)
    assert cart == Cart()


def test_changes_only_the_quantity_of_a_line(cart: Cart, menu: Menu) -> None:
    cart.change_quantity("B", 20)
    assert cart.lines[1] == CartLine(menu.require_item("B"), 20)
    for quantity in (0, 21):
        with pytest.raises(ValueError):
            cart.change_quantity("B", quantity)
    with pytest.raises(NotFound, match="Cart item"):
        cart.change_quantity("C", 1)
    assert [line.quantity for line in cart.lines] == [1, 20]


def test_removing_the_last_line_releases_the_restaurant(cart: Cart) -> None:
    cart.remove_item("B")
    assert (cart.restaurant_id, len(cart.lines)) == ("R01", 1)
    with pytest.raises(NotFound):
        cart.remove_item("B")
    cart.remove_item("A")
    assert cart == Cart()
    cart.add_item(menu_of("R02"), "A", 1)
    assert cart.restaurant_id == "R02"


def test_clear_empties_the_cart(cart: Cart) -> None:
    cart.clear()
    assert cart == Cart()


def test_totals(cart: Cart) -> None:
    assert [line.line_total() for line in cart.lines] == [money("100"), money("459")]
    assert cart.subtotal() == money("559")
    assert cart.total(money("29")) == money("588")
    assert Cart().subtotal() == money("0")


def test_refresh_takes_current_items_and_keeps_quantities(cart: Cart, menu: Menu) -> None:
    changed = Item("B", "Büyük Ayran", money("40"), False)
    menu.categories["Drink"][0] = changed
    cart.refresh(menu)
    assert cart.lines[1] == CartLine(changed, 18)
    assert cart.subtotal() == money("820")


def test_a_failed_refresh_changes_nothing(cart: Cart, menu: Menu) -> None:
    before = deepcopy(cart)
    menu.categories["Main"][0] = replace(menu.require_item("A"), price=money("1"))
    del menu.categories["Drink"]
    with pytest.raises(NotFound):
        cart.refresh(menu)
    assert cart == before


def test_minimum_basket_uses_the_subtotal(cart: Cart) -> None:
    cart.check_basket(money("559"))
    with pytest.raises(Conflict, match="559.01 TL"):
        cart.check_basket(money("559.01"))


def test_customer_values_are_trimmed_and_normalized() -> None:
    customer = Customer(
        None, "  Çağla  Su O'Neil ", " Ada@Example.COM ", Address(" Kadıköy ", " Moda 1 ")
    )
    assert (customer.name, customer.email) == ("Çağla Su O'Neil", "ada@example.com")
    assert customer.address == Address("Kadıköy", "Moda 1")
    assert customer.cart == Cart()


@pytest.mark.parametrize(
    "email", ["", " ", "ada", "ada@", "@example.com", "ada@example", "a b@example.com", "a@b@c.com"]
)
def test_an_invalid_email_is_refused(email: str) -> None:
    with pytest.raises(ValueError, match="e-mail"):
        Customer(None, "Ada", email, Address("Kadıköy", "Moda"))


@pytest.mark.parametrize("name", ["", " ", "A", "A" * 51, "Ada1", "-Ada", "Ada_B"])
def test_an_invalid_name_is_refused(name: str) -> None:
    with pytest.raises(ValueError, match="name"):
        Customer(None, name, "ada@example.com", Address("Kadıköy", "Moda"))


def test_a_customer_needs_a_complete_address() -> None:
    with pytest.raises(ValueError, match="district"):
        Address(" ", "Moda")
    with pytest.raises(ValueError, match="street"):
        Address("Kadıköy", "")
    with pytest.raises(ValueError, match="address"):
        Customer(None, "Ada", "ada@example.com", None)
