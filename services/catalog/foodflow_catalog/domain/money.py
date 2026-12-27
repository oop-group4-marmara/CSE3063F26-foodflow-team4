from dataclasses import dataclass
from decimal import Decimal, InvalidOperation


@dataclass(frozen=True)
class Money:
    amount: Decimal

    def __post_init__(self) -> None:
        if not self.amount.is_finite() or self.amount < 0:
            raise ValueError("Amount must be finite and non-negative.")
        try:
            amount = self.amount.quantize(Decimal("0.01"))
        except InvalidOperation:
            raise ValueError("Amount is too large.") from None
        object.__setattr__(self, "amount", amount)
