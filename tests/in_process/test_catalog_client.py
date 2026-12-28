"""Check that Ordering's HTTP client understands the real Catalog API."""

import logging
import sqlite3
from collections.abc import Iterator
from contextlib import closing
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

import foodflow_catalog
from foodflow_catalog.api.app import create_app
from foodflow_catalog.dal.restaurant_repository import SqliteRestaurantRepository
from foodflow_catalog.domain.catalog import Catalog
from foodflow_ordering.dal.clients import HttpCatalogClient
from foodflow_ordering.domain.errors import NotFound

from .adapters import InProcessCatalog

SEED = Path(foodflow_catalog.__file__).parent / "data" / "restaurants.json"
AT = datetime(2026, 11, 20, 21, 30)


@dataclass(frozen=True)
class FixedClock:
    instant: datetime

    def now(self) -> datetime:
        return self.instant


@pytest.fixture
def catalog() -> Iterator[Catalog]:
    with closing(sqlite3.connect(":memory:", check_same_thread=False)) as db:
        restaurants = SqliteRestaurantRepository(db)
        restaurants.seed(SEED)
        yield Catalog(restaurants, FixedClock(AT))


def test_http_and_in_process_calls_give_the_same_answers(catalog: Catalog) -> None:
    direct = InProcessCatalog(catalog)
    app = create_app(catalog, FixedClock(AT), logging.getLogger("test_catalog"))
    with TestClient(app) as connection:
        http = HttpCatalogClient(connection)

        everything = http.restaurants(None, None)
        assert len(everything) == 6
        assert everything == direct.restaurants(None, None)
        assert http.restaurants("turk", "KADIKÖY") == direct.restaurants("turk", "KADIKÖY")
        for listing in everything:
            id = listing.restaurant.restaurant_id
            assert http.menu(id) == direct.menu(id)
            for at in (AT, datetime(2026, 11, 21, 4, 0)):
                assert http.is_open(id, at) == direct.is_open(id, at)
        for call in (lambda: http.menu("R99"), lambda: http.is_open("R99", AT)):
            with pytest.raises(NotFound, match="Restaurant not found."):
                call()
