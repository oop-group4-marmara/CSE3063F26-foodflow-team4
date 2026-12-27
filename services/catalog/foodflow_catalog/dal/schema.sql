CREATE TABLE restaurants (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    cuisine TEXT NOT NULL,
    district TEXT NOT NULL,
    minimum_basket TEXT NOT NULL,
    owner_pin TEXT NOT NULL
);

CREATE TABLE opening_hours (
    restaurant_id TEXT NOT NULL,
    day INTEGER NOT NULL CHECK (day BETWEEN 0 AND 6),
    start_time TEXT NOT NULL,
    end_time TEXT NOT NULL,
    PRIMARY KEY (restaurant_id, day),
    FOREIGN KEY (restaurant_id) REFERENCES restaurants(id)
);

CREATE TABLE menu_items (
    id TEXT NOT NULL PRIMARY KEY,
    restaurant_id TEXT NOT NULL,
    position INTEGER NOT NULL,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    price TEXT NOT NULL,
    available INTEGER NOT NULL CHECK (available IN (0, 1)),
    UNIQUE (restaurant_id, position),
    FOREIGN KEY (restaurant_id) REFERENCES restaurants(id)
);
