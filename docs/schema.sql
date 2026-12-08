PRAGMA foreign_keys = ON;

CREATE TABLE customers (
    email TEXT COLLATE NOCASE NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    district TEXT NOT NULL,
    street TEXT NOT NULL
);

CREATE TABLE couriers (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    district TEXT NOT NULL,
    pin TEXT NOT NULL,
    online INTEGER NOT NULL DEFAULT 0 CHECK (online IN (0, 1)),
    active_order_id INTEGER UNIQUE,
    FOREIGN KEY (active_order_id) REFERENCES orders(order_number),
    CHECK (active_order_id IS NULL OR online = 1)
);

CREATE TABLE menu_items (
    id TEXT NOT NULL PRIMARY KEY,
    restaurant_id TEXT NOT NULL,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    price REAL NOT NULL,
    available INTEGER NOT NULL DEFAULT 1 CHECK (available IN (0, 1))
);

CREATE TABLE orders (
    order_number INTEGER PRIMARY KEY,
    customer_email TEXT COLLATE NOCASE NOT NULL,
    restaurant_id TEXT NOT NULL,
    courier_id TEXT,
    status TEXT NOT NULL,
    payment_method TEXT NOT NULL DEFAULT 'CASH_ON_DELIVERY',
    delivery_district TEXT NOT NULL,
    delivery_street TEXT NOT NULL,
    delivery_fee REAL NOT NULL,
    preperation_minutes INTEGER NOT NULL DEFAULT 0,
    placed_at TEXT NOT NULL,
    accepted_at TEXT,
    rejection_reason TEXT,
    FOREIGN KEY (customer_email) REFERENCES customers(email),
    FOREIGN KEY (courier_id) REFERENCES couriers(id)
);

CREATE UNIQUE INDEX one_active_order_per_courier
    ON orders(courier_id)
    WHERE courier_id IS NOT NULL
      AND status IN ('ACCEPTED', 'READY', 'PICKED_UP');

CREATE TABLE order_lines (
    order_number INTEGER NOT NULL,
    line_number INTEGER NOT NULL,
    item_name TEXT NOT NULL,
    unit_price REAL NOT NULL,
    quantity INTEGER NOT NULL,
    PRIMARY KEY (order_number, line_number),
    FOREIGN KEY (order_number) REFERENCES orders(order_number) ON DELETE CASCADE
);
