class NotFound(Exception):
    def __init__(self, what: str) -> None:
        self.what = what
        super().__init__(f"{what} not found.")


class LoginRefused(Exception):
    def __init__(self) -> None:
        super().__init__("Wrong restaurant ID or PIN.")
