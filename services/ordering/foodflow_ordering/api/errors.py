from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from ..domain.errors import Conflict, GatewayUnavailable, NotFound


def add_error_handlers(app: FastAPI) -> None:
    app.add_exception_handler(RequestValidationError, _invalid_request)
    app.add_exception_handler(ValueError, _bad_request)
    app.add_exception_handler(NotFound, _not_found)
    app.add_exception_handler(Conflict, _conflict)
    app.add_exception_handler(GatewayUnavailable, _unavailable)


async def _invalid_request(request: Request, error: Exception) -> JSONResponse:
    assert isinstance(error, RequestValidationError)
    return _refusal(request, 400, _message(error))


async def _bad_request(request: Request, error: Exception) -> JSONResponse:
    return _refusal(request, 400, str(error))


async def _not_found(request: Request, error: Exception) -> JSONResponse:
    return _refusal(request, 404, str(error))


async def _conflict(request: Request, error: Exception) -> JSONResponse:
    return _refusal(request, 409, str(error))


async def _unavailable(request: Request, error: Exception) -> JSONResponse:
    detail = str(error)
    if request.scope["path"].endswith("/accept"):
        # Delivery may hold the assignment even though its reply was lost.
        detail += " Refresh the order and retry if it is still PLACED."
    return _refusal(request, 503, detail)


def _refusal(request: Request, status: int, detail: str) -> JSONResponse:
    # A query can hold text that UTF-8 cannot encode, such as half a surrogate pair.
    detail = detail.encode("utf-8", "replace").decode("utf-8")
    request.state.reason = detail  # read by the request log
    return JSONResponse({"detail": detail}, status)


def _message(error: RequestValidationError) -> str:
    """Describe the first problem without repeating the submitted value."""
    first = error.errors()[0]
    location = first["loc"]
    field = location[-1]
    match first["type"]:
        case "json_invalid":
            return "The request body is not valid JSON."
        case _ if location == ("body",):
            return "The request body must be a JSON object."
        case "missing":
            return f"{field} is required."
        case "string_pattern_mismatch":
            return f"{field} is not valid."
        case "value_error":
            return f"{field} {first['ctx']['error']}"
        case _:
            return f"{field}: {first['msg']}."
