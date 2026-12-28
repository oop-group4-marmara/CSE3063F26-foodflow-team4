from functools import partial

from . import render
from .http import CATALOG, ORDERING, path_id, request


def run() -> None:
    owner = request("POST", f"{CATALOG}/owners/login", json={
        "restaurantId": input("Restaurant ID: ").strip(),
        "pin": input("PIN: ").strip(),
    })
    restaurant_id = owner["restaurantId"]
    owner_request = partial(request, owner_id=restaurant_id)
    menu_url = f"{CATALOG}/restaurants/{restaurant_id}/menu"
    orders_url = f"{ORDERING}/restaurants/{restaurant_id}/orders"

    while True:
        print(f"\n{owner['name']}")
        print("1) Show menu          5) List open orders")
        print("2) Add menu item      6) Accept order")
        print("3) Change price       7) Reject order")
        print("4) Set availability   8) Mark order ready")
        print("0) Log out")
        choice = input(f"owner {restaurant_id} > ").strip().lower()
        with render.errors("Sorry"):
            if choice == "0":
                return
            if choice == "1":
                render.menu(owner_request("GET", menu_url), owner=True)
            elif choice == "2":
                item = owner_request("POST", menu_url, json={
                    "name": input("Name: ").strip(),
                    "category": input("Category: ").strip(),
                    "price": read_price(),
                })
                print(f"Added {item['itemId']} {item['name']}.")
            elif choice == "3":
                item_id = path_id(input("Item ID: ").strip())
                item = owner_request(
                    "PATCH", f"{menu_url}/{item_id}", json={"price": read_price()}
                )
                print(f"Price of {item['itemId']} is now {item['price']} TL.")
            elif choice == "4":
                item_id = path_id(input("Item ID: ").strip())
                answer = input("Available? (y/n): ").strip().lower()
                if answer not in ("y", "n"):
                    print("Sorry: Please answer y or n.")
                    continue
                item = owner_request(
                    "PATCH", f"{menu_url}/{item_id}", json={"available": answer == "y"}
                )
                status = "available" if item["available"] else "unavailable"
                print(f"{item['itemId']} is now {status}.")
            elif choice == "5":
                show_orders(owner_request("GET", orders_url))
            elif choice in ("6", "7", "8"):
                order_id = int(input("Order number: "))
                url = f"{ORDERING}/orders/{order_id}"
                if choice == "6":
                    minutes = int(input("Preparation time in minutes: "))
                    order = owner_request("POST", f"{url}/accept", json={"prepMinutes": minutes})
                    show_acceptance(order)
                elif choice == "7":
                    reason = input("Reason: ").strip()
                    order = owner_request("POST", f"{url}/reject", json={"reason": reason})
                    print(f"Order #{order['orderId']} rejected.")
                else:
                    order = owner_request("POST", f"{url}/ready")
                    print(f"Order #{order['orderId']} is {order['status']}.")
            elif choice != "help":
                print("Sorry: Unknown option.")


def read_price() -> str:
    return input("Price (TL): ").strip().replace(",", ".")


def show_orders(orders: list[dict]) -> None:
    if not orders:
        print("No open orders.")
    for order in orders:
        label = f"#{order['orderId']}  {order['status']}  {order['total']} TL"
        if order.get("prepMinutes") is not None:
            label += f"  prep {order['prepMinutes']} min"
        if order.get("courierId"):
            label += f"  courier {order['courierId']}"
        print(label)
        for line in order["lines"]:
            print(f"    {line['quantity']} x {line['itemName']}")


def show_acceptance(order: dict) -> None:
    courier = order.get("courierId")
    assignment = f"Courier {courier} assigned." if courier else "Waiting for a free courier."
    print(f"Order #{order['orderId']} accepted (ready in {order['prepMinutes']} min). "
          f"{assignment}")
