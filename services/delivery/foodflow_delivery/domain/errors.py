class DeliveryError(Exception):
    def __init__(self, message: str) -> None:
        self.message = message
        super().__init__(message)


class InvalidRequest(DeliveryError):
    pass


class NotFound(DeliveryError):
    pass


class Conflict(DeliveryError):
    pass


class GatewayRefused(Conflict):
    def __init__(self, service: str, status_code: int, message: str) -> None:
        self.service = service
        self.status_code = status_code
        super().__init__(message)


class GatewayUnavailable(DeliveryError):
    def __init__(self, service: str) -> None:
        self.service = service
        super().__init__(f"{service} is unavailable. Try again in a moment.")
