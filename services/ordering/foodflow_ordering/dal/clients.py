import os
import time
from datetime import datetime
from decimal import Decimal
from json import JSONDecodeError
from typing import Any
from urllib.parse import quote

import httpx

from ..domain.catalog_types import Item, Listing, Menu, RestaurantRef
from ..domain.errors import GatewayUnavailable, NotFound
from ..domain.gateways import CatalogGateway, DeliveryGateway
from ..domain.money import Money

TIMEOUT = httpx.Timeout(2.0)
DELIVERY_ATTEMPTS = 3
DELIVERY_RETRY_DELAY = 0.25


class HttpCatalogClient(CatalogGateway):
    """Call Catalog at CATALOG_URL, or on this computer when it is not set."""

    def __init__(
        self, client: httpx.Client | None = None, timeout: httpx.Timeout = TIMEOUT
    ) -> None:
        self._client = client or _connect("CATALOG_URL", "http://localhost:8001")
        self._timeout = timeout

    def restaurants(self, cuisine: str | None, district: str | None) -> list[Listing]:
        filters = {"cuisine": cuisine or "", "district": district or ""}
        return [_listing(row) for row in self._get("/restaurants", filters)]

    def menu(self, restaurant_id: str) -> Menu:
        body = self._get(f"/restaurants/{quote(restaurant_id, safe='')}/menu")
        categories = {
            category: [_item(row) for row in rows]
            for category, rows in body["categories"].items()
        }
        return Menu(_listing(body["restaurant"]), categories)

    def is_open(self, restaurant_id: str, at: datetime) -> bool:
        path = f"/restaurants/{quote(restaurant_id, safe='')}/open"
        return self._get(path, {"at": at.isoformat()})["open"]

    def _get(self, path: str, params: dict[str, str] | None = None) -> Any:
        request = self._client.build_request("GET", path, params=params, timeout=self._timeout)
        return _send(self._client, request, "Catalog", "Restaurant")


class HttpDeliveryClient(DeliveryGateway):
    """Call Delivery at DELIVERY_URL, or on this computer when it is not set."""

    def __init__(
        self, client: httpx.Client | None = None, timeout: httpx.Timeout = TIMEOUT
    ) -> None:
        self._client = client or _connect("DELIVERY_URL", "http://localhost:8003")
        self._timeout = timeout

    def assign(self, order_id: int, restaurant_district: str) -> str | None:
        body = {"orderId": order_id, "restaurantDistrict": restaurant_district}
        return self._courier("POST", "/assignments", body)

    def courier_for(self, order_id: int) -> str | None:
        return self._courier("GET", f"/assignments/{order_id}")

    def _courier(
        self,
        method: str,
        path: str,
        body: dict[str, Any] | None = None,
    ) -> str | None:
        last_error: httpx.HTTPError | None = None

        for attempt in range(DELIVERY_ATTEMPTS):
            request = self._client.build_request(
                method,
                path,
                json=body,
                timeout=self._timeout,
            )

            try:
                response = self._client.send(request)

                if response.status_code == 404:
                    raise NotFound("Order")

                if response.status_code == 400:
                    try:
                        detail = response.json()["detail"]
                    except (JSONDecodeError, KeyError, TypeError) as error:
                        raise GatewayUnavailable("Delivery") from error
                    raise ValueError(detail)

                if response.status_code == 503:
                    if attempt + 1 < DELIVERY_ATTEMPTS:
                        time.sleep(DELIVERY_RETRY_DELAY)
                        continue
                    raise GatewayUnavailable("Delivery")

                response.raise_for_status()

                try:
                    data = response.json()
                except JSONDecodeError as error:
                    raise GatewayUnavailable("Delivery") from error

                if not isinstance(data, dict) or "courierId" not in data:
                    raise GatewayUnavailable("Delivery")

                return data["courierId"]

            except httpx.HTTPError as error:
                last_error = error
                if attempt + 1 < DELIVERY_ATTEMPTS:
                    time.sleep(DELIVERY_RETRY_DELAY)
                    continue
                raise GatewayUnavailable("Delivery") from last_error

        raise GatewayUnavailable("Delivery")


def _connect(variable: str, default: str) -> httpx.Client:
    # A proxy set on the computer must not receive the calls between the services.
    return httpx.Client(base_url=os.getenv(variable, default), trust_env=False)


def _send(client: httpx.Client, request: httpx.Request, service: str, missing: str) -> Any:
    try:
        response = client.send(request)
        if response.status_code == 404:
            raise NotFound(missing)
        if response.status_code == 400:
            raise ValueError(response.json()["detail"])
        return response.raise_for_status().json()
    except (httpx.HTTPError, JSONDecodeError) as error:
        raise GatewayUnavailable(service) from error


def _listing(row: dict[str, Any]) -> Listing:
    return Listing(
        restaurant=RestaurantRef(row["restaurantId"], row["name"], row["district"]),
        cuisine=row["cuisine"],
        open=row["open"],
        minimum_basket=Money(Decimal(row["minimumBasket"])),
    )


def _item(row: dict[str, Any]) -> Item:
    return Item(row["itemId"], row["name"], Money(Decimal(row["price"])), row["available"])