"""Shared console prompts and formatting for service replies."""

from collections.abc import Iterator
from contextlib import contextmanager

from .http import ServiceError

BAR = "================================"


@contextmanager
def errors(prefix: str = "Error") -> Iterator[None]:
    """Return to the same menu after a refused command."""
    try:
        yield
    except ServiceError as error:
        print(f"{prefix}: {error}")
    except ValueError:
        print(f"{prefix}: Please enter a whole number.")
    except (KeyError, TypeError, AttributeError):
        print(f"{prefix}: Unexpected service response. Please try again.")


def header(customer: dict | None = None) -> None:
    print(f"\n{BAR}\n            FOODFLOW")
    if customer:
        print(f"Customer: {customer['name']}\nE-mail: {customer['email']}")
    print(BAR)


def choice(*options: str, zero: str = "Back") -> int:
    while True:
        for number, label in enumerate(options, 1):
            print(f"{number}. {label}")
        print(f"0. {zero}\n")
        while True:
            answer = input("Your choice: ").strip().lower()
            if answer == "help":
                break
            if answer in map(str, range(len(options) + 1)):
                return int(answer)
            print("Please enter one of the available options.")


def fields(*labels: str) -> list[str] | None:
    values = []
    for label in labels:
        value = input(f"{label}: ").strip()
        if value == "0":
            return None
        values.append(value)
    return values


def restaurants(rows: list[dict], cuisine: str, district: str) -> None:
    print("\nRestaurants")
    print(f"Cuisine: {cuisine or 'All'} | District: {district or 'All'}")
    if not rows:
        if cuisine or district:
            print("No restaurants match the selected filters.")
        else:
            print("No restaurants are available.")
        return

    table = [("ID", "Name", "Cuisine", "District", "Status", "Delivery fee")]
    for row in rows:
        table.append((
            row["restaurantId"], row["name"], row["cuisine"], row["district"],
            "Open" if row["open"] else "Closed", f"{row['deliveryFee']} TL",
        ))
    widths = [max(map(len, column)) for column in zip(*table)]
    for row in table:
        print(" | ".join(value.ljust(width) for value, width in zip(row, widths)).rstrip())


def menu(data: dict, *, owner: bool = False) -> None:
    restaurant = data["restaurant"]
    if owner:
        status = "open" if restaurant["open"] else "closed"
        print(f"{restaurant['name']} ({status})")
    else:
        print(f"\nMenu - {restaurant['name']}")
    if not data["categories"]:
        print("This restaurant has no menu items.")
    for category, items in data["categories"].items():
        print(f"\n{category}")
        for item in items:
            name = item["name"] + ("" if item["available"] else " (unavailable)")
            print(f"  {item['itemId']:<8} {name:<24} {item['price']:>8} TL")


def lines(items: list[dict], *, cart: bool = False) -> None:
    for item in items:
        code = f"{item['itemId']:<8} " if cart else ""
        label = item["itemName"] + ("" if item.get("available", True) else " (unavailable)")
        print(f"  {code}{item['quantity']} x {label} "
              f"@ {item['unitPrice']} TL = {item['lineTotal']} TL")


def summary(data: dict, restaurant: str, *, cart: bool = False) -> None:
    print(f"Restaurant: {restaurant}")
    lines(data["lines"], cart=cart)
    print(f"Subtotal: {data['subtotal']} TL")
    print(f"Delivery fee: {data['deliveryFee']} TL")
    print(f"Total: {data['total']} TL")


def address(data: dict) -> str:
    return f"{data['street']}, {data['district']}"


def receipt(order: dict) -> None:
    print(f"\n{BAR}\n            RECEIPT\n{BAR}")
    print(f"Order number: {order['orderId']}")
    print(f"Status: {order['status']}")
    summary(order, order["restaurant"]["name"])
    print(f"Delivery address: {address(order['deliveryAddress'])}")
    print(f"Payment method: {order['paymentMethod'].replace('_', ' ').capitalize()}")
    print(BAR)
