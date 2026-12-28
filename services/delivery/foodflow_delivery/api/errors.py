"""Turn domain errors and FastAPI validation errors into {"detail": …} replies."""

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from ..domain.errors import (
    Conflict,
    DeliveryError,
    GatewayUnavailable,
    InvalidRequest,
    NotFound,
)

# A subclass gets the status of its parent: GatewayRefused is a Conflict.
_STATUSES: dict[type[DeliveryError], int] = {
    InvalidRequest: 400,
    NotFound: 404,
    Conflict: 409,
    GatewayUnavailable: 503,
}


# GRASP Pure Fabrication: the only place that knows both errors and HTTP.
class ErrorMapper:
    @staticmethod
    def status_for(exc: DeliveryError) -> int:
        return next(
            (status for kind, status in _STATUSES.items() if isinstance(exc, kind)),
            500,
        )

    @staticmethod
    async def handle(request: Request, exc: DeliveryError) -> JSONResponse:
        return _refusal(request, ErrorMapper.status_for(exc), exc.message)

    @staticmethod
    async def handle_validation(
        request: Request, exc: RequestValidationError
    ) -> JSONResponse:
        return _refusal(request, 400, _message(exc))


def add_error_handlers(app: FastAPI) -> None:
    app.add_exception_handler(DeliveryError, ErrorMapper.handle)
    app.add_exception_handler(RequestValidationError, ErrorMapper.handle_validation)


def _refusal(request: Request, status: int, detail: str) -> JSONResponse:
    # A request can hold text that UTF-8 cannot encode, such as half a surrogate pair.
    detail = detail.encode("utf-8", "replace").decode("utf-8")
    request.state.reason = detail  # read by the request log
    return JSONResponse({"detail": detail}, status)


def _message(error: RequestValidationError) -> str:
    """Describe the first problem without repeating the submitted value."""
    first = error.errors()[0]
    location = first["loc"]
    if first["type"] == "json_invalid":
        return "The request body is not valid JSON."
    if location == ("body",):
        return "The request body must be a JSON object."
    if first["type"] == "missing":
        return f"{location[-1]} is required."
    return f"{location[-1]}: {first['msg']}."
