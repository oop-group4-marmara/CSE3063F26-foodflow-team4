from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from ..domain.errors import LoginRefused, NotFound


def add_error_handlers(app: FastAPI) -> None:
    app.add_exception_handler(RequestValidationError, _invalid_request)
    app.add_exception_handler(ValueError, _bad_request)
    app.add_exception_handler(LoginRefused, _bad_request)
    app.add_exception_handler(NotFound, _not_found)


async def _invalid_request(request: Request, error: Exception) -> JSONResponse:
    assert isinstance(error, RequestValidationError)
    return _refusal(request, 400, _message(error))


async def _bad_request(request: Request, error: Exception) -> JSONResponse:
    return _refusal(request, 400, str(error))


async def _not_found(request: Request, error: Exception) -> JSONResponse:
    return _refusal(request, 404, str(error))


def _refusal(request: Request, status: int, detail: str) -> JSONResponse:
    request.state.reason = detail
    return JSONResponse({"detail": detail}, status)


def _message(error: RequestValidationError) -> str:
    """Describe the first problem without repeating the submitted value."""
    first = error.errors()[0]
    field = first["loc"][-1]
    match first["type"]:
        case "json_invalid":
            return "The request body is not valid JSON."
        case "missing":
            return f"{field} is required."
        case "string_pattern_mismatch":
            return f"{field} is not valid."
        case "value_error":
            return f"{field} {first['ctx']['error']}"
        case _:
            return f"{field}: {first['msg']}."
