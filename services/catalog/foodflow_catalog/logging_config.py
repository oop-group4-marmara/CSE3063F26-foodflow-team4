import logging
from pathlib import Path


def project_root() -> Path:
    cwd = Path.cwd()
    return next(
        (p for p in (cwd, *cwd.parents) if (p / "pyproject.toml").is_file()),
        cwd,
    )


def configure_logging() -> logging.Logger:
    """Write this service's records to logs/catalog.log once per event."""
    logger = logging.getLogger("foodflow_catalog")
    logger.setLevel(logging.INFO)
    logger.propagate = False

    log_dir = project_root() / "logs"
    log_dir.mkdir(exist_ok=True)
    path = log_dir / "catalog.log"

    for handler in logger.handlers:
        if isinstance(handler, logging.FileHandler) and handler.baseFilename == str(path):
            return logger

    handler = logging.FileHandler(path, encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(message)s"))
    logger.addHandler(handler)
    return logger
