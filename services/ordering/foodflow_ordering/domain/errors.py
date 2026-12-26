class NotFound(Exception):
    def __init__(self, what: str) -> None:
        self.what = what
        super().__init__(f"{what} not found.")


class Conflict(Exception):
    def __init__(self, message: str) -> None:
        self.message = message
        super().__init__(message)


class GatewayUnavailable(Exception):
    def __init__(self, service: str) -> None:
        self.service = service
        super().__init__(f"{service} is unavailable.")
