CREATE TABLE IF NOT EXISTS customers (
    customer_id INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT NOT NULL,
    email       TEXT NOT NULL UNIQUE,
    district    TEXT NOT NULL,
    street      TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS carts (
    customer_id   INTEGER PRIMARY KEY
                  REFERENCES customers(customer_id) ON DELETE CASCADE,
    restaurant_id TEXT
);

CREATE TABLE IF NOT EXISTS cart_lines (
    customer_id  INTEGER NOT NULL
                 REFERENCES customers(customer_id) ON DELETE CASCADE,
    position     INTEGER NOT NULL,
    item_id      TEXT NOT NULL,
    item_name    TEXT NOT NULL,
    unit_price   TEXT NOT NULL,
    quantity     INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 20),
    available    INTEGER NOT NULL CHECK (available IN (0, 1)),
    PRIMARY KEY (customer_id, position),
    UNIQUE (customer_id, item_id)
);

CREATE TABLE IF NOT EXISTS orders (
    order_id         INTEGER PRIMARY KEY AUTOINCREMENT
                     CHECK (order_id > 0),
    customer_id      INTEGER NOT NULL
                     REFERENCES customers(customer_id),
    restaurant_id    TEXT NOT NULL,
    restaurant_name  TEXT NOT NULL,
    restaurant_district TEXT NOT NULL,
    address_district TEXT NOT NULL,
    address_street   TEXT NOT NULL,
    delivery_fee     TEXT NOT NULL,
    placed_at        TEXT NOT NULL,
    status           TEXT NOT NULL
                     CHECK (status IN (
                         'PLACED', 'ACCEPTED', 'READY', 'PICKED_UP',
                         'DELIVERED', 'REJECTED', 'CANCELLED'
                     )),
    accepted_at      TEXT,
    prep_minutes     INTEGER CHECK (
                         prep_minutes IS NULL OR prep_minutes BETWEEN 5 AND 90
                     ),
    reason           TEXT
);

CREATE TABLE IF NOT EXISTS order_lines (
    order_id   INTEGER NOT NULL
               REFERENCES orders(order_id) ON DELETE CASCADE,
    position   INTEGER NOT NULL,
    item_id    TEXT NOT NULL,
    item_name  TEXT NOT NULL,
    unit_price TEXT NOT NULL,
    quantity   INTEGER NOT NULL CHECK (quantity BETWEEN 1 AND 20),
    PRIMARY KEY (order_id, position)
);

CREATE TABLE IF NOT EXISTS district_settings (
    id               INTEGER PRIMARY KEY CHECK (id = 1),
    same_district_km TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS districts (
    name TEXT PRIMARY KEY NOT NULL
);

CREATE TABLE IF NOT EXISTS district_distances (
    a  TEXT NOT NULL REFERENCES districts(name),
    b  TEXT NOT NULL REFERENCES districts(name),
    km TEXT NOT NULL,
    PRIMARY KEY (a, b),
    CHECK (a < b)
);
