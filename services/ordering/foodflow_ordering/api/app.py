from collections.abc import Awaitable, Callable
from http import HTTPStatus
from logging import Logger
from typing import Any
from urllib.parse import quote

from fastapi import FastAPI, Request, Response

from .controllers import Controllers
from .errors import add_error_handlers
from .routes import order_routes, shopping_routes


class OrderingApp(FastAPI):
    def openapi(self) -> dict[str, Any]:
        """Leave out the 422 replies that FastAPI documents, since they are sent as 400."""
        schema = super().openapi()
        for path in schema["paths"].values():
            for operation in path.values():
                operation["responses"].pop("422", None)
        for name in ("HTTPValidationError", "ValidationError"):
            schema["components"]["schemas"].pop(name, None)
        return schema


def create_app(controllers: Controllers, logger: Logger) -> FastAPI:
    app = OrderingApp(title="FoodFlow Ordering")
    app.state.controllers = controllers
    app.state.logger = logger
    app.include_router(shopping_routes)
    app.include_router(order_routes)
    add_error_handlers(app)
    app.middleware("http")(_log_request)
    return app


async def _log_request(
    request: Request, call_next: Callable[[Request], Awaitable[Response]]
) -> Response:
    logger = request.app.state.logger
    # Quote the path so that it cannot start a new log line.
    route = f"{request.method} {quote(request.scope["path"])}"
    try:
        response = await call_next(request)
    except Exception:
        logger.exception("%s 500", route)
        raise
    if response.status_code < 400:
        logger.info("%s %s", route, response.status_code)
    else:
        reason = getattr(request.state, "reason", HTTPStatus(response.status_code).phrase)
        logger.warning("%s %s %s", route, response.status_code, _one_line(reason))
    return response


def _one_line(text: str) -> str:
    """Escape line breaks and other control characters that came from a request."""
    return "".join(c if c.isprintable() else repr(c)[1:-1] for c in text)
