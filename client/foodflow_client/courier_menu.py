from . import render
from .http import DELIVERY, request


def run() -> None:
    courier = request("POST", f"{DELIVERY}/couriers/login", json={
        "courierId": input("Courier ID: ").strip(),
        "pin": input("PIN: ").strip(),
    })
    courier_id = courier["courierId"]
    base = f"{DELIVERY}/couriers/{courier_id}"
    district = courier["district"]

    while True:
        status = "online" if courier["online"] else "offline"
        action = "offline" if courier["online"] else "online"
        location = f", {district}" if district else ""
        print(f"\n{courier['name']} ({status}{location})")
        print(f"1) Go {action}")
        print("2) Pick up order")
        print("3) Deliver order")
        print("4) Show active order")
        print("0) Log out")
        choice = input(f"courier {courier_id} > ").strip().lower()
        with render.errors("Sorry"):
            if choice == "0":
                return
            if choice == "1":
                courier = request("POST", f"{base}/{action}")
                district = courier["district"]
                status = "online" if courier["online"] else "offline"
                print(f"You are now {status}.")
                if courier.get("currentOrderId") is not None:
                    print(f"New order assigned: #{courier['currentOrderId']}.")
            elif choice == "2":
                number = int(input("Order number: "))
                job = request("POST", f"{base}/pickup/{number}")
                print(f"Order #{job['orderId']} picked up.")
            elif choice == "3":
                number = int(input("Order number: "))
                job = request("POST", f"{base}/deliver/{number}")
                print(f"Order #{job['orderId']} delivered.")
                # The delivery reply contains the completed job, not the new district or job.
                district = None
                next_job = request("GET", f"{base}/job")["job"]
                if next_job:
                    print(f"New order assigned: #{next_job['orderId']}.")
            elif choice == "4":
                show_job(request("GET", f"{base}/job")["job"])
            elif choice != "help":
                print("Sorry: Unknown option.")


def show_job(job: dict | None) -> None:
    if job is None:
        print("No active order.")
        return
    order = job["order"]
    restaurant = order["restaurant"]
    print(f"#{job['orderId']}  {order['orderStatus']}  "
          f"{restaurant['name']} ({restaurant['district']})  ->  "
          f"{render.address(order['deliveryAddress'])}")
