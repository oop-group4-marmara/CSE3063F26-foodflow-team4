from datetime import datetime
from typing import Annotated, Any

from fastapi import APIRouter, Depends, Header, Path, Query, Request
from pydantic import BeforeValidator

from ..domain.catalog import Catalog
from ..domain.clock import Clock
from ..domain.money import Money
from .schemas import (
    ErrorOut,
    ItemChangeIn,
    ItemOut,
    ListingOut,
    MenuOut,
    NewItemIn,
    OpenOut,
    OwnerLoginIn,
    OwnerOut,
)

BAD_REQUEST: dict[int | str, dict[str, Any]] = {400: {"model": ErrorOut}}
NOT_FOUND: dict[int | str, dict[str, Any]] = {404: {"model": ErrorOut}}

# Async routes run one at a time on the event loop, so requests can share one
# database connection and a menu edit cannot overwrite another.
restaurant_routes = APIRouter(tags=["Restaurants and menus"], responses=BAD_REQUEST)
owner_routes = APIRouter(tags=["Owner operations"], responses=BAD_REQUEST)


async def _catalog(request: Request) -> Catalog:
    return request.app.state.catalog


async def _clock(request: Request) -> Clock:
    return request.app.state.clock


def _local_time(text: str) -> datetime:
    try:
        at = datetime.fromisoformat(text)
    except ValueError:
        at = None
    if at is None or at.tzinfo is not None or "T" not in text:
        raise ValueError("must be a local date-time such as 2026-11-20T21:30.")
    return at


CatalogDep = Annotated[Catalog, Depends(_catalog)]
ClockDep = Annotated[Clock, Depends(_clock)]
RestaurantId = Annotated[str, Path(pattern="^R[0-9]+$")]
ItemId = Annotated[str, Path(alias="itemId", pattern="^R[0-9]+-[0-9]+$")]
OwnerId = Annotated[str, Header(alias="X-Restaurant-Id", pattern="^R[0-9]+$")]
LocalTime = Annotated[datetime, BeforeValidator(_local_time), Query()]


@restaurant_routes.get("/restaurants")
async def restaurants(
    catalog: CatalogDep, cuisine: str | None = None, district: str | None = None
) -> list[ListingOut]:
    return [
        ListingOut.of(restaurant, is_open)
        for restaurant, is_open in catalog.restaurants(cuisine, district)
    ]


@restaurant_routes.get("/restaurants/{id}/menu", responses=NOT_FOUND)
async def menu(catalog: CatalogDep, id: RestaurantId) -> MenuOut:
    restaurant, is_open = catalog.menu(id)
    return MenuOut(
        restaurant=ListingOut.of(restaurant, is_open),
        categories={
            category: [ItemOut.of(item) for item in items]
            for category, items in restaurant.items_by_category().items()
        },
    )


@restaurant_routes.get("/restaurants/{id}/open", responses=NOT_FOUND)
async def is_open(
    catalog: CatalogDep, clock: ClockDep, id: RestaurantId, at: LocalTime | None = None
) -> OpenOut:
    at = clock.now() if at is None else at
    return OpenOut(restaurant_id=id, at=at, open=catalog.is_open(id, at))


@owner_routes.post("/owners/login")
async def login(catalog: CatalogDep, body: OwnerLoginIn) -> OwnerOut:
    restaurant = catalog.login(body.restaurant_id, body.pin)
    return OwnerOut(restaurant_id=restaurant.restaurant_id, name=restaurant.name)


@owner_routes.post("/restaurants/{id}/menu", status_code=201, responses=NOT_FOUND)
async def add_item(
    catalog: CatalogDep, id: RestaurantId, owner_id: OwnerId, body: NewItemIn
) -> ItemOut:
    return ItemOut.of(
        catalog.add_item(id, owner_id, body.name, body.category, Money(body.price))
    )


@owner_routes.patch("/restaurants/{id}/menu/{itemId}", responses=NOT_FOUND)
async def change_item(
    catalog: CatalogDep, id: RestaurantId, item_id: ItemId, owner_id: OwnerId, body: ItemChangeIn
) -> ItemOut:
    price = None if body.price is None else Money(body.price)
    return ItemOut.of(catalog.change_item(id, owner_id, item_id, price, body.available))
