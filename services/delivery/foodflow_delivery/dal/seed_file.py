import json
import sqlite3
from collections.abc import Iterator
from contextlib import contextmanager
from decimal import Decimal
from pathlib import Path
from typing import Any


@contextmanager
def read_seed(path: Path) -> Iterator[Any]:
    """Give the content of the file and report every problem with it clearly."""
    try:
        yield json.loads(
            path.read_text(encoding="utf-8"), parse_float=Decimal, parse_int=Decimal
        )
    except OSError as error:
        raise RuntimeError(f"Could not read {path}.") from error
    except KeyError as error:
        reason = f"{error.args[0]} is missing."
        raise RuntimeError(f"Invalid data in {path}: {reason}") from error
    except (ArithmeticError, TypeError, ValueError, sqlite3.Error) as error:
        raise RuntimeError(f"Invalid data in {path}: {error}") from error
