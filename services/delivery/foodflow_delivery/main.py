from fastapi import FastAPI

from .dal.clock import AppClock
from .logging_config import configure_logging

app = FastAPI(title="FoodFlow Delivery")
app.state.clock = AppClock()
app.state.logger = configure_logging()
