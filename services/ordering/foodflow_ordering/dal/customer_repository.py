import sqlite3
from decimal import Decimal, InvalidOperation

from ..domain.cart import Cart, CartLine
from ..domain.catalog_types import Item
from ..domain.customer import Address, Customer
from ..domain.errors import NotFound
from ..domain.money import Money
from ..domain.repositories import CustomerRepository


class SqliteCustomerRepository(CustomerRepository):
    def __init__(self, db: sqlite3.Connection) -> None:
        self._db = db
        self._db.execute("PRAGMA foreign_keys = ON")

    def all(self) -> list[Customer]:
        rows = self._db.execute(
            "SELECT customer_id, name, email, district, street "
            "FROM customers ORDER BY customer_id"
        ).fetchall()
        return [self._load_customer(row) for row in rows]

    def get(self, id: int) -> Customer:
        row = self._db.execute(
            "SELECT customer_id, name, email, district, street "
            "FROM customers WHERE customer_id = ?",
            (id,),
        ).fetchone()

        if row is None:
            raise NotFound("Customer")
        return self._load_customer(row)

    def find_by_email(self, email: str) -> Customer | None:
        row = self._db.execute(
            "SELECT customer_id, name, email, district, street "
            "FROM customers WHERE email = ?",
            (email,),
        ).fetchone()

        return None if row is None else self._load_customer(row)

    def save(self, customer: Customer) -> Customer:
        if customer.customer_id is None:
            cursor = self._db.execute(
                "INSERT INTO customers (name, email, district, street) "
                "VALUES (?, ?, ?, ?)",
                (
                    customer.name,
                    customer.email,
                    customer.address.district,
                    customer.address.street,
                ),
            )
            customer.customer_id = cursor.lastrowid
        else:
            self._db.execute(
                "UPDATE customers SET name = ?, email = ?, district = ?, street = ? "
                "WHERE customer_id = ?",
                (
                    customer.name,
                    customer.email,
                    customer.address.district,
                    customer.address.street,
                    customer.customer_id,
                ),
            )

        customer_id = customer.customer_id
        if customer_id is None:
            raise RuntimeError("Customer insert did not assign an ID.")

        self._db.execute(
            "INSERT INTO carts (customer_id, restaurant_id) "
            "VALUES (?, ?) "
            "ON CONFLICT(customer_id) DO UPDATE "
            "SET restaurant_id = excluded.restaurant_id",
            (customer_id, customer.cart.restaurant_id),
        )

        self._db.execute(
            "DELETE FROM cart_lines WHERE customer_id = ?",
            (customer_id,),
        )

        self._db.executemany(
            "INSERT INTO cart_lines "
            "(customer_id, position, item_id, item_name, unit_price, "
            "quantity, available) "
            "VALUES (?, ?, ?, ?, ?, ?, ?)",
            [
                (
                    customer_id,
                    position,
                    line.item.item_id,
                    line.item.name,
                    str(line.item.price.amount),
                    line.quantity,
                    int(line.item.available),
                )
                for position, line in enumerate(customer.cart.lines)
            ],
        )

        return customer

    def _load_customer(self, row: tuple) -> Customer:
        customer_id, name, email, district, street = row

        cart_row = self._db.execute(
            "SELECT restaurant_id FROM carts WHERE customer_id = ?",
            (customer_id,),
        ).fetchone()

        restaurant_id = None if cart_row is None else cart_row[0]

        line_rows = self._db.execute(
            "SELECT item_id, item_name, unit_price, quantity, available "
            "FROM cart_lines WHERE customer_id = ? ORDER BY position",
            (customer_id,),
        ).fetchall()

        lines = []
        for item_id, item_name, unit_price, quantity, available in line_rows:
            try:
                item = Item(
                    item_id=item_id,
                    name=item_name,
                    price=Money(Decimal(unit_price)),
                    available=bool(available),
                )
                lines.append(CartLine(item=item, quantity=quantity))
            except (InvalidOperation, TypeError, ValueError) as error:
                raise RuntimeError(
                    f"Invalid cart data for customer {customer_id}"
                ) from error

        cart = Cart(restaurant_id=restaurant_id, lines=lines)

        try:
            return Customer(
                customer_id=customer_id,
                name=name,
                email=email,
                address=Address(district=district, street=street),
                cart=cart,
            )
        except (InvalidOperation, TypeError, ValueError) as error:
            raise RuntimeError(
                f"Invalid customer data for customer {customer_id}"
            ) from error
