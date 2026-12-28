-- Delivery's own database. jobs doubles as the assignment history.
CREATE TABLE IF NOT EXISTS couriers (
    courier_id       TEXT PRIMARY KEY,
    name             TEXT NOT NULL,
    pin              TEXT NOT NULL,
    district         TEXT NOT NULL,
    online           INTEGER NOT NULL DEFAULT 0 CHECK (online IN (0, 1)),
    current_order_id INTEGER
);

CREATE TABLE IF NOT EXISTS jobs (
    order_id            INTEGER PRIMARY KEY CHECK (order_id > 0),
    courier_id          TEXT NOT NULL REFERENCES couriers (courier_id),
    restaurant_district TEXT NOT NULL,
    status              TEXT NOT NULL
        CHECK (status IN ('ASSIGNED', 'PICKED_UP', 'DELIVERED')),
    assigned_at         TEXT NOT NULL,
    picked_up_at        TEXT,
    delivered_at        TEXT
);

-- BR-16: a courier holds at most one unfinished job.
CREATE UNIQUE INDEX IF NOT EXISTS one_active_job_per_courier
    ON jobs (courier_id) WHERE status <> 'DELIVERED';

-- position is the insertion order; queued_at can go back after a restart.
CREATE TABLE IF NOT EXISTS waiting (
    position            INTEGER PRIMARY KEY AUTOINCREMENT,
    order_id            INTEGER NOT NULL UNIQUE CHECK (order_id > 0),
    restaurant_district TEXT NOT NULL,
    queued_at           TEXT NOT NULL
);

-- Kilometres are TEXT so that they stay exact Decimals.
CREATE TABLE IF NOT EXISTS district_settings (
    id               INTEGER PRIMARY KEY CHECK (id = 1),
    same_district_km TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS district_distances (
    a  TEXT NOT NULL,
    b  TEXT NOT NULL,
    km TEXT NOT NULL,
    PRIMARY KEY (a, b)
);
