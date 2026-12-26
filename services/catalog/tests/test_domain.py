from calendar import Day
from copy import deepcopy
from datetime import datetime, time
from decimal import Decimal

import pytest

from foodflow_catalog.domain.catalog import Catalog
from foodflow_catalog.domain.clock import Clock
from foodflow_catalog.domain.errors import LoginRefused, NotFound
from foodflow_catalog.domain.menu_item import MenuItem
from foodflow_catalog.domain.money import Money
from foodflow_catalog.domain.opening_hours import OpeningHours, TimeRange
from foodflow_catalog.domain.repositories import RestaurantRepository
from foodflow_catalog.domain.restaurant import Restaurant


class FakeRestaurants(RestaurantRepository):
    def __init__(self, *restaurants: Restaurant) -> None:
        self.rows = {r.restaurant_id: r for r in restaurants}
        self.saves = 0

    def all(self) -> list[Restaurant]:
        return deepcopy(list(self.rows.values()))

    def get(self, id: str) -> Restaurant:
        if id not in self.rows:
            raise NotFound("Restaurant")
        return deepcopy(self.rows[id])

    def save(self, restaurant: Restaurant) -> None:
        self.rows[restaurant.restaurant_id] = deepcopy(restaurant)
        self.saves += 1


class SharedRestaurants(FakeRestaurants):
    """Return the stored instance and fail every save."""

    def get(self, id: str) -> Restaurant:
        return self.rows[id]

    def save(self, restaurant: Restaurant) -> None:
        raise OSError("Disk full.")


def money(amount: str) -> Money:
    return Money(Decimal(amount))


def hours(**days: str) -> OpeningHours:
    schedule = {}
    for day, interval in days.items():
        start, end = interval.split("-")
        schedule[Day[day]] = TimeRange(time.fromisoformat(start), time.fromisoformat(end))
    return OpeningHours(schedule)


def restaurant(id: str, name: str, cuisine: str, district: str) -> Restaurant:
    return Restaurant(
        restaurant_id=id,
        name=name,
        cuisine=cuisine,
        district=district,
        minimum_basket=money("200"),
        owner_pin="5560",
        opening_hours=hours(FRIDAY="11:00-02:00", SUNDAY="12:00-22:00"),
        menu=[
            MenuItem(f"{id}-01", "Classic Burger", "Burger", money("290")),
            MenuItem(f"{id}-02", "Ayran", "Drink", money("40")),
            MenuItem(f"{id}-03", "Cheeseburger", "Burger", money("320")),
        ],
    )


@pytest.fixture
def repository() -> FakeRestaurants:
    return FakeRestaurants(
        restaurant("R01", "Kebapçı Mehmet", "Turkish", "Kadıköy"),
        restaurant("R03", "Burger Station", "American", "Şişli"),
        restaurant("R04", "Yeşil Tabak", "Vegan", "Kadıköy"),
        restaurant("R05", "Dönerci Usta", "Turkish", "Üsküdar"),
    )


@pytest.fixture
def catalog(repository: FakeRestaurants, fixed_clock: Clock) -> Catalog:
    return Catalog(repository, fixed_clock)


# BR-10. 2026-11-20 is a Friday.
@pytest.mark.parametrize(
    "moment, is_open",
    [
        ("2026-11-20T10:59", False),  # Friday, before opening
        ("2026-11-20T11:00", True),  # opening time is included
        ("2026-11-20T23:30", True),
        ("2026-11-21T01:30", True),  # Saturday, still Friday's interval
        ("2026-11-21T02:00", False),  # closing time is excluded
        ("2026-11-22T12:00", True),  # Sunday
        ("2026-11-22T22:00", False),
        ("2026-11-23T01:30", False),  # Monday: Sunday did not run past midnight
        ("2026-11-24T12:00", False),  # Tuesday has no entry
    ],
)
def test_restaurant_is_open_only_within_its_hours(
    catalog: Catalog, moment: str, is_open: bool
) -> None:
    assert catalog.is_open("R03", datetime.fromisoformat(moment)) is is_open


# BR-10: the week wraps from Sunday night into Monday morning.
def test_sunday_night_interval_runs_into_monday() -> None:
    sunday = hours(SUNDAY="18:00-02:00")

    assert sunday.is_open(datetime(2026, 11, 23, 1, 59))
    assert not sunday.is_open(datetime(2026, 11, 22, 1, 0))


def test_equal_start_and_end_is_closed() -> None:
    assert not hours(FRIDAY="11:00-11:00").is_open(datetime(2026, 11, 20, 11, 0))


def test_opening_state_uses_the_clock_without_a_time(catalog: Catalog) -> None:
    assert catalog.is_open("R03", None)
    assert catalog.menu("R03")[1]
    assert all(is_open for _, is_open in catalog.restaurants(None, None))


@pytest.mark.parametrize(
    "cuisine, district, expected",
    [
        (None, None, ["R01", "R03", "R04", "R05"]),
        (" \t ", "", ["R01", "R03", "R04", "R05"]),
        ("  tUr  ", None, ["R01", "R05"]),
        (None, "  KAD  ", ["R01", "R04"]),
        ("tur", "kad", ["R01"]),
        ("tur", "şiş", []),
        (None, "KADIKÖY", ["R01", "R04"]),
        (None, "şİŞ", ["R03"]),
        (None, "Kadikoy", []),
        ("T.*", None, []),
    ],
)
def test_filters_match_part_of_the_text_ignoring_case(
    catalog: Catalog, cuisine: str | None, district: str | None, expected: list[str]
) -> None:
    found = catalog.restaurants(cuisine, district)
    assert [r.restaurant_id for r, _ in found] == expected


def test_menu_groups_items_in_catalog_order(catalog: Catalog) -> None:
    categories = catalog.menu("R03")[0].items_by_category()

    assert list(categories) == ["Burger", "Drink"]
    assert [i.name for i in categories["Burger"]] == ["Classic Burger", "Cheeseburger"]


def test_unknown_restaurant_is_not_found(catalog: Catalog) -> None:
    with pytest.raises(NotFound, match="Restaurant not found."):
        catalog.menu("R99")
    with pytest.raises(NotFound):
        catalog.is_open("R99", None)


def test_owner_logs_in_only_with_the_right_pin(catalog: Catalog) -> None:
    assert catalog.login(" R03 ", " 5560 ").name == "Burger Station"
    for id, pin in (("R03", "0000"), ("R03", ""), ("R99", "5560"), ("", "5560")):
        with pytest.raises(LoginRefused, match="Wrong restaurant ID or PIN."):
            catalog.login(id, pin)


def test_pin_is_not_in_the_text_form(repository: FakeRestaurants) -> None:
    assert "5560" not in repr(repository.get("R03"))


# BR-17
def test_new_item_gets_the_next_free_id_and_is_saved(
    catalog: Catalog, repository: FakeRestaurants
) -> None:
    item = catalog.add_item("R03", "R03", "Fries", "Side", money("90"))

    assert (item.item_id, item.available) == ("R03-04", True)
    assert repository.get("R03").item("R03-04") == item
    assert len(repository.get("R01").menu) == 3


def test_new_item_skips_ids_in_use() -> None:
    burgers = restaurant("R03", "Burger Station", "American", "Şişli")
    del burgers.menu[0]

    assert burgers.add_item("Fries", "Side", money("90")).item_id == "R03-04"


# BR-17
def test_price_and_availability_changes_are_saved(
    catalog: Catalog, repository: FakeRestaurants
) -> None:
    catalog.change_item("R03", "R03", "R03-01", money("310"), None)
    assert repository.get("R03").item("R03-01").price == money("310")
    assert repository.get("R03").item("R03-01").available

    for available in (False, False, True):
        catalog.change_item("R03", "R03", "R03-01", None, available)
        assert repository.get("R03").item("R03-01").available is available
    assert repository.get("R03").item("R03-01").price == money("310")


# BR-17: only the owner's own restaurant is affected.
def test_owner_cannot_change_another_restaurant(
    catalog: Catalog, repository: FakeRestaurants
) -> None:
    with pytest.raises(NotFound, match="Restaurant not found."):
        catalog.add_item("R03", "R01", "Fries", "Side", money("90"))
    with pytest.raises(NotFound, match="Restaurant not found."):
        catalog.change_item("R03", "R01", "R03-01", money("1"), None)
    assert repository.saves == 0


def test_invalid_menu_changes_are_refused_and_not_saved(
    catalog: Catalog, repository: FakeRestaurants
) -> None:
    with pytest.raises(ValueError):
        catalog.change_item("R03", "R03", "R03-01", money("0"), False)
    with pytest.raises(ValueError):
        catalog.change_item("R03", "R03", "R03-01", None, None)
    with pytest.raises(NotFound, match="Item not found."):
        catalog.change_item("R03", "R03", "R03-99", money("10"), None)
    with pytest.raises(ValueError):
        catalog.add_item("R03", "R03", "  ", "Side", money("90"))
    with pytest.raises(ValueError):
        catalog.add_item("R03", "R03", "Fries", "", money("90"))
    with pytest.raises(ValueError):
        catalog.add_item("R03", "R03", "Fries", "Side", money("0"))
    assert repository.saves == 0


# BR-17: a change that cannot be stored must not stay in memory.
def test_failed_save_leaves_the_menu_unchanged(fixed_clock: Clock) -> None:
    stored = restaurant("R03", "Burger Station", "American", "Şişli")
    before = deepcopy(stored.menu)
    catalog = Catalog(SharedRestaurants(stored), fixed_clock)

    with pytest.raises(OSError):
        catalog.add_item("R03", "R03", "Fries", "Side", money("90"))
    assert stored.menu == before
    with pytest.raises(OSError):
        catalog.change_item("R03", "R03", "R03-01", money("999"), False)
    assert stored.menu == before


def test_schedule_is_read_only() -> None:
    schedule = {Day.FRIDAY: TimeRange(time(11), time(23))}
    friday = OpeningHours(schedule)
    schedule.clear()

    with pytest.raises((AttributeError, TypeError)):
        friday.schedule.clear()
    assert friday.is_open(datetime(2026, 11, 20, 12, 0))
    assert deepcopy(friday) == friday


@pytest.mark.parametrize("amount", ["-1", "NaN", "Infinity", "1E+27"])
def test_money_refuses_invalid_amounts(amount: str) -> None:
    with pytest.raises(ValueError):
        money(amount)


def test_restaurant_refuses_blank_fields_and_duplicate_items() -> None:
    with pytest.raises(ValueError):
        restaurant("R03", " ", "American", "Şişli")
    burgers = restaurant("R03", "Burger Station", "American", "Şişli")
    with pytest.raises(ValueError):
        Restaurant(
            "R03",
            "Burger Station",
            "American",
            "Şişli",
            money("200"),
            "5560",
            burgers.opening_hours,
            burgers.menu * 2,
        )
