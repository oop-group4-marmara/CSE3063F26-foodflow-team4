import re
from typing import Annotated, Any

from fastapi import APIRouter, Depends, Header, Path, Request
from pydantic import BeforeValidator

from ..domain.customer import Address
from ..domain.order_status import OrderStatus
from .controllers import Controllers
from .schemas import (
    ITEM_ID,
    MAX_NUMBER,
    RESTAURANT_ID,
    AcceptanceOut,
    AcceptIn,
    AddItemIn,
    CancelIn,
    CartOut,
    CompletionOut,
    CustomerOut,
    ErrorOut,
    JobOut,
    LoginIn,
    MenuOut,
    OrderViewOut,
    QuantityIn,
    ReceiptOut,
    RegistrationIn,
    RejectIn,
    RestaurantOut,
    StatusOut,
)


def _errors(*statuses: int) -> dict[int | str, dict[str, Any]]:
    return {status: {"model": ErrorOut} for status in statuses}


def _number(text: str) -> str:
    # int() also reads forms such as "+1" and "1_0".
    if not re.fullmatch("[0-9]+", text):
        raise ValueError("must be a positive whole number.")
    return text


def _controllers(request: Request) -> Controllers:
    return request.app.state.controllers


# The routes are plain functions, so FastAPI runs each one in a worker thread and a
# call to Catalog or Delivery cannot stop other requests.
shopping_routes = APIRouter(
    prefix="/customers", tags=["Customers, carts and checkout"], responses=_errors(400)
)
order_routes = APIRouter(tags=["Orders"], responses=_errors(400, 404))

ControllersDep = Annotated[Controllers, Depends(_controllers)]
Number = Annotated[int, BeforeValidator(_number), Path(gt=0, le=MAX_NUMBER)]
RestaurantId = Annotated[str, Path(pattern=RESTAURANT_ID)]
MenuRestaurantId = Annotated[str, Path(alias="restaurantId", pattern=RESTAURANT_ID)]
ItemId = Annotated[str, Path(alias="itemId", pattern=ITEM_ID)]
OwnerId = Annotated[str, Header(alias="X-Restaurant-Id", pattern=RESTAURANT_ID)]


@shopping_routes.post("", status_code=201, responses=_errors(409))
def register(controllers: ControllersDep, body: RegistrationIn) -> CustomerOut:
    address = Address(body.address.district, body.address.street)
    with controllers.registration() as shopping:
        return CustomerOut.of(shopping.register(body.name, body.email, address))


@shopping_routes.post("/login", responses=_errors(404))
def login(controllers: ControllersDep, body: LoginIn) -> CustomerOut:
    with controllers.read_shopping() as shopping:
        return CustomerOut.of(shopping.login(body.email))


@shopping_routes.get("/{id}/restaurants", responses=_errors(404, 503))
def restaurants(
    controllers: ControllersDep,
    id: Number,
    cuisine: str | None = None,
    district: str | None = None,
) -> list[RestaurantOut]:
    with controllers.read_shopping() as shopping:
        return [
            RestaurantOut.of_listing(listing, fee)
            for listing, fee in shopping.restaurants(id, cuisine, district)
        ]


@shopping_routes.get("/{id}/restaurants/{restaurantId}/menu", responses=_errors(404, 503))
def menu(controllers: ControllersDep, id: Number, restaurant_id: MenuRestaurantId) -> MenuOut:
    with controllers.read_shopping() as shopping:
        return MenuOut.of(*shopping.menu(id, restaurant_id))


@shopping_routes.get("/{id}/cart", responses=_errors(404, 503))
def cart(controllers: ControllersDep, id: Number) -> CartOut:
    with controllers.read_shopping() as shopping:
        return CartOut.of(*shopping.cart(id))


@shopping_routes.post("/{id}/cart/items", responses=_errors(404, 409, 503))
def add_item(controllers: ControllersDep, id: Number, body: AddItemIn) -> CartOut:
    with controllers.edit_shopping(id) as shopping:
        return CartOut.of(
            *shopping.add_item(id, body.restaurant_id, body.item_id, body.quantity)
        )


@shopping_routes.patch("/{id}/cart/items/{itemId}", status_code=204, responses=_errors(404))
def change_quantity(
    controllers: ControllersDep, id: Number, item_id: ItemId, body: QuantityIn
) -> None:
    with controllers.edit_shopping(id) as shopping:
        shopping.change_quantity(id, item_id, body.quantity)


@shopping_routes.delete("/{id}/cart/items/{itemId}", status_code=204, responses=_errors(404))
def remove_item(controllers: ControllersDep, id: Number, item_id: ItemId) -> None:
    with controllers.edit_shopping(id) as shopping:
        shopping.remove_item(id, item_id)


@shopping_routes.delete("/{id}/cart", status_code=204, responses=_errors(404))
def clear_cart(controllers: ControllersDep, id: Number) -> None:
    with controllers.edit_shopping(id) as shopping:
        shopping.clear_cart(id)


@shopping_routes.post("/{id}/orders", status_code=201, responses=_errors(404, 409, 503))
def place_order(controllers: ControllersDep, id: Number) -> ReceiptOut:
    with controllers.edit_shopping(id) as shopping:
        return ReceiptOut.of(shopping.place_order(id))


@order_routes.get("/customers/{id}/orders", responses=_errors(503))
def history(controllers: ControllersDep, id: Number) -> list[OrderViewOut]:
    with controllers.read_orders() as orders:
        return [OrderViewOut.of_view(view) for view in orders.history(id)]


@order_routes.post("/orders/{id}/cancel", responses=_errors(409))
def cancel(controllers: ControllersDep, id: Number, body: CancelIn) -> StatusOut:
    with controllers.edit_orders() as orders:
        return StatusOut.of(orders.cancel(id, body.customer_id))


@order_routes.get("/restaurants/{id}/orders", responses=_errors(503))
def restaurant_orders(
    controllers: ControllersDep,
    id: RestaurantId,
    owner_id: OwnerId,
    status: OrderStatus | None = None,
) -> list[OrderViewOut]:
    with controllers.read_orders() as orders:
        return [
            OrderViewOut.of_view(view)
            for view in orders.restaurant_orders(id, owner_id, status)
        ]


@order_routes.post("/orders/{id}/accept", responses=_errors(409, 503))
def accept(
    controllers: ControllersDep, id: Number, owner_id: OwnerId, body: AcceptIn
) -> AcceptanceOut:
    with controllers.edit_orders() as orders:
        return AcceptanceOut.of_view(orders.accept(id, owner_id, body.prep_minutes))


@order_routes.post("/orders/{id}/reject", responses=_errors(409))
def reject(
    controllers: ControllersDep, id: Number, owner_id: OwnerId, body: RejectIn
) -> StatusOut:
    with controllers.edit_orders() as orders:
        return StatusOut.of(orders.reject(id, owner_id, body.reason))


@order_routes.post("/orders/{id}/ready", responses=_errors(409))
def ready(controllers: ControllersDep, id: Number, owner_id: OwnerId) -> StatusOut:
    with controllers.edit_orders() as orders:
        return StatusOut.of(orders.ready(id, owner_id))


@order_routes.get("/orders/{id}/job")
def job(controllers: ControllersDep, id: Number) -> JobOut:
    with controllers.read_orders() as orders:
        return JobOut.of(orders.job(id))


@order_routes.post("/orders/{id}/picked-up", responses=_errors(409))
def picked_up(controllers: ControllersDep, id: Number) -> StatusOut:
    with controllers.edit_orders() as orders:
        return StatusOut.of(orders.picked_up(id))


@order_routes.post("/orders/{id}/delivered", responses=_errors(409))
def delivered(controllers: ControllersDep, id: Number) -> CompletionOut:
    with controllers.edit_orders() as orders:
        return CompletionOut.of(orders.delivered(id))
