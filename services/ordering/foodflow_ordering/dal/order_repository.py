import sqlite3
from collections.abc import Callable
from datetime import datetime
from decimal import Decimal, InvalidOperation

from ..domain.catalog_types import RestaurantRef
from ..domain.customer import Address
from ..domain.errors import Conflict, NotFound
from ..domain.money import Money
from ..domain.order import Order, OrderLine
from ..domain.order_status import OrderStatus, OrderStatusConflict
from ..domain.repositories import OrderRepository


def _to_text(value: datetime | None) -> str | None:
    return None if value is None else value.isoformat()


def _to_time(value: str | None) -> datetime | None:
    return None if value is None else datetime.fromisoformat(value)


class SqliteOrderRepository(OrderRepository):
    def __init__(self, db: sqlite3.Connection, rollback: Callable[[], None]) -> None:
        self._db = db
        self._rollback = rollback
        self._db.execute("PRAGMA foreign_keys = ON")

    def all(self) -> list[Order]:
        rows = self._db.execute(
            "SELECT order_id FROM orders ORDER BY order_id"
        ).fetchall()
        return [self.get(row[0]) for row in rows]

    def get(self, id: int) -> Order:
        row = self._db.execute(
            "SELECT order_id, customer_id, restaurant_id, restaurant_name, "
            "restaurant_district, address_district, address_street, "
            "delivery_fee, placed_at, status, accepted_at, prep_minutes, reason "
            "FROM orders WHERE order_id = ?",
            (id,),
        ).fetchone()

        if row is None:
            raise NotFound("Order")
        return self._to_order(row)

    def by_customer(self, id: int) -> list[Order]:
        rows = self._db.execute(
            "SELECT order_id, customer_id, restaurant_id, restaurant_name, "
            "restaurant_district, address_district, address_street, "
            "delivery_fee, placed_at, status, accepted_at, prep_minutes, reason "
            "FROM orders WHERE customer_id = ?",
            (id,),
        ).fetchall()
        return [self._to_order(row) for row in rows]

    def by_restaurant(
        self,
        id: str,
        status: OrderStatus | None,
    ) -> list[Order]:
        if status is None:
            rows = self._db.execute(
                "SELECT order_id, customer_id, restaurant_id, restaurant_name, "
                "restaurant_district, address_district, address_street, "
                "delivery_fee, placed_at, status, accepted_at, prep_minutes, reason "
                "FROM orders WHERE restaurant_id = ?",
                (id,),
            ).fetchall()
        else:
            rows = self._db.execute(
                "SELECT order_id, customer_id, restaurant_id, restaurant_name, "
                "restaurant_district, address_district, address_street, "
                "delivery_fee, placed_at, status, accepted_at, prep_minutes, reason "
                "FROM orders WHERE restaurant_id = ? AND status = ?",
                (id, str(status)),
            ).fetchall()

        return [self._to_order(row) for row in rows]

    def insert_and_clear_cart(self, order: Order) -> Order:
        if order.order_id is not None:
            raise ValueError("A new order must not already have an order number.")

        cursor = self._db.execute(
            "INSERT INTO orders "
            "(customer_id, restaurant_id, restaurant_name, "
            "restaurant_district, address_district, address_street, "
            "delivery_fee, placed_at, status, accepted_at, prep_minutes, reason) "
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (
                order.customer_id,
                order.restaurant.restaurant_id,
                order.restaurant.name,
                order.restaurant.district,
                order.delivery_address.district,
                order.delivery_address.street,
                str(order.delivery_fee.amount),
                order.placed_at.isoformat(),
                str(order.status),
                _to_text(order.accepted_at),
                order.prep_minutes,
                order.reason,
            ),
        )

        order.order_id = cursor.lastrowid
        if order.order_id is None:
            raise RuntimeError("Order insert did not assign an order number.")

        self._db.executemany(
            "INSERT INTO order_lines "
            "(order_id, position, item_id, item_name, unit_price, quantity) "
            "VALUES (?, ?, ?, ?, ?, ?)",
            [
                (
                    order.order_id,
                    position,
                    line.item_id,
                    line.item_name,
                    str(line.unit_price.amount),
                    line.quantity,
                )
                for position, line in enumerate(order.lines)
            ],
        )

        self._db.execute(
            "UPDATE carts SET restaurant_id = NULL WHERE customer_id = ?",
            (order.customer_id,),
        )
        self._db.execute(
            "DELETE FROM cart_lines WHERE customer_id = ?",
            (order.customer_id,),
        )

        return order

    def save(self, order: Order, expected_status: OrderStatus) -> None:
        if order.order_id is None:
            raise NotFound("Order")

        cursor = self._db.execute(
            "UPDATE orders SET "
            "customer_id = ?, restaurant_id = ?, restaurant_name = ?, "
            "restaurant_district = ?, address_district = ?, address_street = ?, "
            "delivery_fee = ?, placed_at = ?, status = ?, accepted_at = ?, "
            "prep_minutes = ?, reason = ? "
            "WHERE order_id = ? AND status = ?",
            (
                order.customer_id,
                order.restaurant.restaurant_id,
                order.restaurant.name,
                order.restaurant.district,
                order.delivery_address.district,
                order.delivery_address.street,
                str(order.delivery_fee.amount),
                order.placed_at.isoformat(),
                str(order.status),
                _to_text(order.accepted_at),
                order.prep_minutes,
                order.reason,
                order.order_id,
                str(expected_status),
            ),
        )

        if cursor.rowcount == 0:
            self._rollback()
            raise OrderStatusConflict(order.order_id, expected_status)

        self._db.execute(
            "DELETE FROM order_lines WHERE order_id = ?",
            (order.order_id,),
        )
        self._db.executemany(
            "INSERT INTO order_lines "
            "(order_id, position, item_id, item_name, unit_price, quantity) "
            "VALUES (?, ?, ?, ?, ?, ?)",
            [
                (
                    order.order_id,
                    position,
                    line.item_id,
                    line.item_name,
                    str(line.unit_price.amount),
                    line.quantity,
                )
                for position, line in enumerate(order.lines)
            ],
        )

    def _to_order(self, row: tuple) -> Order:
        (
            order_id,
            customer_id,
            restaurant_id,
            restaurant_name,
            restaurant_district,
            address_district,
            address_street,
            delivery_fee,
            placed_at,
            status,
            accepted_at,
            prep_minutes,
            reason,
        ) = row

        line_rows = self._db.execute(
            "SELECT item_id, item_name, unit_price, quantity "
            "FROM order_lines WHERE order_id = ? ORDER BY position",
            (order_id,),
        ).fetchall()

        try:
            lines = tuple(
                OrderLine(
                    item_id=item_id,
                    item_name=item_name,
                    unit_price=Money(Decimal(unit_price)),
                    quantity=quantity,
                )
                for item_id, item_name, unit_price, quantity in line_rows
            )

            return Order(
                order_id=order_id,
                customer_id=customer_id,
                restaurant=RestaurantRef(
                    restaurant_id=restaurant_id,
                    name=restaurant_name,
                    district=restaurant_district,
                ),
                delivery_address=Address(
                    district=address_district,
                    street=address_street,
                ),
                lines=lines,
                delivery_fee=Money(Decimal(delivery_fee)),
                placed_at=datetime.fromisoformat(placed_at),
                status=OrderStatus(status),
                accepted_at=_to_time(accepted_at),
                prep_minutes=prep_minutes,
                reason=reason,
            )
        except (
            InvalidOperation,
            ArithmeticError,
            Conflict,
            TypeError,
            ValueError,
        ) as error:
            raise RuntimeError(f"Invalid order data for order {order_id}") from error
