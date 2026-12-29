"""Endpoints of docs/api/delivery.md, and the app that serves them.

GRASP Controller: a router parses the request, calls DeliveryDesk once and maps
the result. Refusals are mapped in errors.py.

The routes are plain functions, so FastAPI runs each one in a worker thread. A call
to Ordering then cannot stop other requests, and every unit of work opens its own
SQLite connection.
"""

from collections.abc import Awaitable, Callable
from http import HTTPStatus
from logging import Logger
from typing import Annotated, Any
from urllib.parse import quote

from fastapi import APIRouter, Depends, FastAPI, Path, Request, Response

from ..domain.delivery_desk import DeliveryDesk
from .errors import add_error_handlers
from .schemas import (
    MAX_ORDER_ID,
    AssignmentIn,
    AssignmentOut,
    CourierOut,
    CurrentJobOut,
    ErrorOut,
    JobOut,
    LoginIn,
)


def _errors(*statuses: int) -> dict[int | str, dict[str, Any]]:
    return {status: {"model": ErrorOut} for status in statuses}


courier_routes = APIRouter(prefix="/couriers", tags=["Couriers and jobs"])
assignment_routes = APIRouter(prefix="/assignments", tags=["Assignments"])


def _desk(request: Request) -> DeliveryDesk:
    return request.app.state.desk


Desk = Annotated[DeliveryDesk, Depends(_desk)]
OrderId = Annotated[int, Path(alias="orderId", le=MAX_ORDER_ID)]


@courier_routes.post("/login", responses=_errors(400, 404))
def login(desk: Desk, body: LoginIn) -> CourierOut:
    return CourierOut.from_domain(desk.login(body.courier_id, body.pin))


@courier_routes.post("/{id}/online", responses=_errors(400, 404, 409))
def go_online(desk: Desk, id: str) -> CourierOut:
    return CourierOut.from_domain(desk.go_online(id))


@courier_routes.post("/{id}/offline", responses=_errors(400, 404, 409))
def go_offline(desk: Desk, id: str) -> CourierOut:
    return CourierOut.from_domain(desk.go_offline(id))


@courier_routes.get("/{id}/job", responses=_errors(400, 404, 409, 503))
def current_job(desk: Desk, id: str) -> CurrentJobOut:
    return CurrentJobOut.from_domain(desk.current_job(id))


@courier_routes.post("/{id}/pickup/{orderId}", responses=_errors(400, 404, 409, 503))
def pick_up(desk: Desk, id: str, order_id: OrderId) -> JobOut:
    return JobOut.from_domain(desk.pick_up(id, order_id))


@courier_routes.post("/{id}/deliver/{orderId}", responses=_errors(400, 404, 409, 503))
def deliver(desk: Desk, id: str, order_id: OrderId) -> JobOut:
    return JobOut.from_domain(desk.deliver(id, order_id))


@assignment_routes.post("", responses=_errors(400))
def create(desk: Desk, body: AssignmentIn) -> AssignmentOut:
    return AssignmentOut.from_domain(
        desk.assign(body.order_id, body.restaurant_district)
    )


@assignment_routes.get("/{orderId}", responses=_errors(400, 404))
def get(desk: Desk, order_id: OrderId) -> AssignmentOut:
    return AssignmentOut.from_domain(desk.assignment_for(order_id))


class DeliveryApp(FastAPI):
    def openapi(self) -> dict[str, Any]:
        """Leave out the 422 replies that FastAPI documents, since they are sent as 400."""
        schema = super().openapi()
        for path in schema["paths"].values():
            for operation in path.values():
                operation["responses"].pop("422", None)
        for name in ("HTTPValidationError", "ValidationError"):
            schema["components"]["schemas"].pop(name, None)
        return schema


def create_app(desk: DeliveryDesk, logger: Logger) -> FastAPI:
    app = DeliveryApp(title="FoodFlow Delivery")
    app.state.desk = desk
    app.state.logger = logger
    app.include_router(courier_routes)
    app.include_router(assignment_routes)
    add_error_handlers(app)
    app.middleware("http")(_log_request)
    return app


async def _log_request(
    request: Request, call_next: Callable[[Request], Awaitable[Response]]
) -> Response:
    """Log the route, outcome and reason. Never log a request body or a PIN."""
    logger = request.app.state.logger
    # Quote the path so that it cannot start a new log line.
    route = f"{request.method} {quote(request.scope['path'])}"
    try:
        response = await call_next(request)
    except Exception:
        logger.exception("%s 500", route)
        raise
    if response.status_code < 400:
        logger.info("%s %s", route, response.status_code)
    else:
        reason = getattr(
            request.state, "reason", HTTPStatus(response.status_code).phrase
        )
        logger.warning("%s %s %s", route, response.status_code, _one_line(reason))
    return response


def _one_line(text: str) -> str:
    """Escape line breaks and other control characters that came from a request."""
    return "".join(c if c.isprintable() else repr(c)[1:-1] for c in text)
