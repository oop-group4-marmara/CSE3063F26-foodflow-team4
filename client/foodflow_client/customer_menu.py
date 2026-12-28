from . import render
from .http import ORDERING, path_id, request


def identify(*, register: bool) -> dict | None:
    if register:
        print("\nRegister a new customer\nEnter 0 to go back.")
        fields = render.fields("Name", "E-mail", "District", "Street")
        if not fields:
            return None
        name, email, district, street = fields
        return request("POST", f"{ORDERING}/customers", json={
            "name": name, "email": email,
            "address": {"district": district, "street": street},
        })

    print("\nContinue with an existing e-mail\nEnter 0 to go back.")
    fields = render.fields("E-mail")
    if fields:
        return request("POST", f"{ORDERING}/customers/login", json={"email": fields[0]})
    return None


def run(customer: dict) -> bool:
    """Return True to change customer, False to exit FoodFlow."""
    base = f"{ORDERING}/customers/{customer['customerId']}"
    while True:
        render.header(customer)
        choice = render.choice(
            "Browse restaurants", "Change customer", "Place order",
            "View cart", "My orders", "Cancel order", zero="Exit",
        )
        with render.errors():
            if choice == 0:
                return False
            if choice == 1:
                browse(base)
            elif choice == 2:
                return True
            elif choice == 3:
                place_order(base, customer["address"])
            elif choice == 4:
                manage_cart(base)
            elif choice == 5:
                show_orders(base)
            elif choice == 6:
                cancel_order(customer["customerId"])


def browse(base: str) -> None:
    url = f"{base}/restaurants"
    cuisine = district = ""
    rows = request("GET", url)
    while True:
        render.restaurants(rows, cuisine, district)
        print()
        choice = render.choice("Filter restaurants", "Clear filters", "View a menu")
        if choice == 0:
            return
        with render.errors():
            if choice == 3:
                view_menu(base)
            elif choice == 2:
                rows = request("GET", url)
                cuisine = district = ""
            else:
                print("Leave a field blank for all values. Enter 0 to cancel.")
                filters = render.fields("Cuisine", "District")
                if filters:
                    params = {"cuisine": filters[0], "district": filters[1]}
                    rows = request("GET", url, params=params)
                    cuisine, district = filters


def view_menu(base: str) -> None:
    print("Enter 0 to cancel.")
    fields = render.fields("Restaurant ID")
    if not fields:
        return
    restaurant_id = path_id(fields[0])
    menu = request("GET", f"{base}/restaurants/{restaurant_id}/menu")
    render.menu(menu)
    while True:
        print()
        if render.choice("Add an item to the cart") == 0:
            return
        print("Enter 0 to cancel.")
        fields = render.fields("Item ID", "Quantity")
        if not fields:
            continue
        with render.errors():
            cart = request("POST", f"{base}/cart/items", json={
                "restaurantId": menu["restaurant"]["restaurantId"],
                "itemId": fields[0], "quantity": int(fields[1]),
            })
            print("Added to the cart.")
            render.summary(cart, menu["restaurant"]["name"], cart=True)


def manage_cart(base: str) -> None:
    url = f"{base}/cart"
    while True:
        print("\nCart")
        # Ordering can still remove items when Catalog cannot refresh the prices.
        with render.errors():
            cart = request("GET", url)
            if not cart["lines"]:
                print("Your cart is empty.")
                return
            render.summary(cart, cart["restaurantId"], cart=True)
        while True:
            print()
            choice = render.choice("Change a quantity", "Remove an item", "Empty the cart")
            if choice == 0:
                return
            with render.errors():
                if choice == 3:
                    request("DELETE", url)
                    print("The cart is now empty.")
                    return
                print("Enter 0 to cancel.")
                fields = render.fields("Item ID")
                if not fields:
                    continue
                item_url = f"{url}/items/{path_id(fields[0])}"
                if choice == 2:
                    request("DELETE", item_url)
                    print("The item was removed from the cart.")
                else:
                    quantity = render.fields("New quantity")
                    if not quantity:
                        continue
                    request("PATCH", item_url, json={"quantity": int(quantity[0])})
                    print("The quantity was changed.")
                break


def place_order(base: str, address: dict) -> None:
    print("\nPlace order")
    cart = request("GET", f"{base}/cart")
    if cart["lines"]:
        render.summary(cart, cart["restaurantId"], cart=True)
        print(f"Delivery address: {render.address(address)}")
        print("Payment method: Cash on delivery\n")
    else:
        print("Your cart is empty.")
    while True:
        answer = input("Confirm the order? (y/n): ").strip().lower()
        if answer in ("n", "no"):
            print("The order was not placed. Your cart is unchanged.")
            return
        if answer in ("y", "yes"):
            render.receipt(request("POST", f"{base}/orders"))
            return
        print("Please answer y or n.")


def show_orders(base: str) -> None:
    print("\nMy orders")
    orders = request("GET", f"{base}/orders")
    if not orders:
        print("You have not placed any orders yet.")
    for order in orders:
        print(f"\nOrder #{order['orderId']} - {order['restaurant']['name']} - {order['status']}")
        print(f"Courier: {order.get('courierId') or 'Unassigned'}")
        render.lines(order["lines"])
        print(f"Total: {order['total']} TL")


def cancel_order(customer_id: int) -> None:
    number = input("Order number (0 to go back): ").strip()
    if number == "0":
        return
    order = request(
        "POST", f"{ORDERING}/orders/{int(number)}/cancel", json={"customerId": customer_id}
    )
    print(f"Order #{order['orderId']} cancelled.")
