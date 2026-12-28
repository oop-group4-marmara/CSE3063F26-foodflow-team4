import sqlite3
import sys
from functools import partial
from pathlib import Path

from .api.app import create_app
from .api.controllers import Controllers
from .dal.clients import HttpCatalogClient, HttpDeliveryClient
from .dal.clock import AppClock
from .dal.unit_of_work import SqliteUnitOfWork
from .logging_config import configure_logging, project_root

SEED = Path(__file__).parent / "data" / "districts.json"

try:
    logger = configure_logging()
except OSError as error:
    sys.exit(f"Ordering did not start. {error}")

try:
    clock = AppClock()
    database = project_root() / "data" / "state" / "ordering.db"
    database.parent.mkdir(parents=True, exist_ok=True)
    SqliteUnitOfWork(database).create_schema()
    with SqliteUnitOfWork(database) as uow:
        uow.districts.seed(SEED)
        uow.commit()
    controllers = Controllers(
        partial(SqliteUnitOfWork, database), HttpCatalogClient(), HttpDeliveryClient(), clock
    )
except (OSError, RuntimeError, ValueError, sqlite3.Error) as error:
    logger.error("Ordering did not start. %s", error)
    sys.exit(f"Ordering did not start. {error}")

app = create_app(controllers, logger)
