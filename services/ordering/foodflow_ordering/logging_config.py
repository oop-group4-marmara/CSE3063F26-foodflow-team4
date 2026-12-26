import logging
from pathlib import Path


def configure_logging() -> logging.Logger:
    """Write this service's records to logs/ordering.log once per event."""
    logger = logging.getLogger("foodflow_ordering")
    logger.setLevel(logging.INFO)
    logger.propagate = False

    cwd = Path.cwd()
    root = next(
        (p for p in (cwd, *cwd.parents) if (p / "pyproject.toml").is_file()),
        cwd,
    )
    log_dir = root / "logs"
    log_dir.mkdir(exist_ok=True)
    path = log_dir / "ordering.log"

    for handler in logger.handlers:
        if isinstance(handler, logging.FileHandler) and handler.baseFilename == str(path):
            return logger

    handler = logging.FileHandler(path, encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(message)s"))
    logger.addHandler(handler)
    return logger
