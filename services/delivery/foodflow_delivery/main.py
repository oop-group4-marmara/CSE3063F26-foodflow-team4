"""Composition root: connect the API, the domain, the DAL, Ordering and the clock.

Run from the repository root:
    uvicorn foodflow_delivery.main:app --port 8003
"""

import sqlite3
import sys
from contextlib import closing
from pathlib import Path

from .api.routes import create_app
from .dal.clients import HttpOrderingClient
from .dal.clock import AppClock
from .dal.courier_repository import SqliteCourierRepository
from .dal.district_repository import SqliteDistrictRepository
from .dal.unit_of_work import SqliteUnitOfWork
from .domain.delivery_desk import DeliveryDesk
from .domain.dispatcher import Dispatcher
from .logging_config import configure_logging

SEEDS = Path(__file__).parent / "data"


def _database_path() -> Path:
    cwd = Path.cwd()
    root = next(
        (p for p in (cwd, *cwd.parents) if (p / "pyproject.toml").is_file()), cwd
    )
    return root / "data" / "state" / "delivery.db"


try:
    logger = configure_logging()
except OSError as error:
    sys.exit(f"Delivery did not start. {error}")

try:
    clock = AppClock()
    database = _database_path()
    database.parent.mkdir(parents=True, exist_ok=True)
    units_of_work = SqliteUnitOfWork(database)
    units_of_work.create_schema()
    with closing(sqlite3.connect(database)) as db, db:  # `db` commits the seeds
        SqliteCourierRepository(db).seed(SEEDS / "couriers.json")
        district_repository = SqliteDistrictRepository(db)
        district_repository.seed(SEEDS / "districts.json")
        districts = district_repository.load_map()
    ordering = HttpOrderingClient()
except (OSError, RuntimeError, ValueError, sqlite3.Error) as error:
    logger.error("Delivery did not start. %s", error)
    sys.exit(f"Delivery did not start. {error}")

desk = DeliveryDesk(
    # A new unit of work for each use, so that threads never share a connection.
    lambda: SqliteUnitOfWork(database),
    ordering,
    Dispatcher(districts),
    districts,
    clock,
)
app = create_app(desk, logger)
