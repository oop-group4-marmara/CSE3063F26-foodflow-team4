"""Synchronous calls to the three FoodFlow services."""

from typing import Any
from urllib.parse import quote

import httpx

import os

CATALOG = os.getenv("CATALOG_URL", "http://127.0.0.1:8001")
ORDERING = os.getenv("ORDERING_URL", "http://127.0.0.1:8002")
DELIVERY = os.getenv("DELIVERY_URL", "http://127.0.0.1:8003")



class ServiceError(Exception):
    """A single message that can be shown at the current prompt."""


def path_id(value: str) -> str:
    # Keep an ID in one URL segment. A bare ".." would target the parent route.
    if value in ("", ".", "..") or "/" in value:
        raise ServiceError("Please enter a valid ID.")
    return quote(value, safe="")


def request(
    method: str,
    url: str,
    *,
    json: dict | None = None,
    params: dict[str, str] | None = None,
    owner_id: str | None = None,
) -> Any:
    headers = {"X-Restaurant-Id": owner_id} if owner_id is not None else {}
    try:
        response = httpx.request(
            method, url, headers=headers, json=json, params=params,
            timeout=5.0, trust_env=False,
        )
    except httpx.RequestError:
        raise ServiceError(
            "Cannot reach the service. Check that it is running and try again."
        ) from None
    except (httpx.InvalidURL, ValueError):
        raise ServiceError("Please check the input and try again.") from None

    if response.status_code == 204:
        return None
    try:
        data = response.json()
    except ValueError:
        data = None

    if not response.is_success:
        detail = data.get("detail") if isinstance(data, dict) else None
        if isinstance(detail, str) and detail.strip():
            raise ServiceError(" ".join(detail.split()))
        if response.status_code == 503:
            raise ServiceError("Service unavailable. Try again in a moment.")
        if response.is_server_error:
            raise ServiceError("The service could not complete the request. Please try again.")
        raise ServiceError("Request refused. Please check the input and try again.")

    if not isinstance(data, (dict, list)):
        raise ServiceError("Unexpected service response. Please try again.")
    return data
