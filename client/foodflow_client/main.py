"""Run the console with python -m foodflow_client.main."""

from . import courier_menu, customer_menu, owner_menu, render


def main() -> None:
    try:
        while True:
            render.header()
            choice = render.choice(
                "Register a new customer",
                "Continue with an existing e-mail",
                "Restaurant owner",
                "Courier",
                zero="Exit",
            )
            if choice == 0:
                break
            if choice in (1, 2):
                with render.errors():
                    customer = customer_menu.identify(register=choice == 1)
                    if customer and not customer_menu.run(customer):
                        break
            else:
                with render.errors("Sorry"):
                    if choice == 3:
                        owner_menu.run()
                    else:
                        courier_menu.run()
    except (EOFError, KeyboardInterrupt):
        pass
    print("\nGoodbye.")


if __name__ == "__main__":
    main()
