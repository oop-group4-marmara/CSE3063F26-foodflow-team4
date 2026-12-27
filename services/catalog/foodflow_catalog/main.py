import sqlite3
import sys
from pathlib import Path

from .api.app import create_app
from .dal.clock import AppClock
from .dal.restaurant_repository import SqliteRestaurantRepository
from .domain.catalog import Catalog
from .logging_config import configure_logging, project_root

SEED = Path(__file__).parent / "data" / "restaurants.json"

try:
    logger = configure_logging()
except OSError as error:
    sys.exit(f"Catalog did not start. {error}")

try:
    clock = AppClock()
    database = project_root() / "data" / "state" / "catalog.db"
    database.parent.mkdir(parents=True, exist_ok=True)
    restaurants = SqliteRestaurantRepository(sqlite3.connect(database, check_same_thread=False))
    restaurants.seed(SEED)
except (OSError, RuntimeError, ValueError, sqlite3.Error) as error:
    logger.error("Catalog did not start. %s", error)
    sys.exit(f"Catalog did not start. {error}")

app = create_app(Catalog(restaurants, clock), clock, logger)
