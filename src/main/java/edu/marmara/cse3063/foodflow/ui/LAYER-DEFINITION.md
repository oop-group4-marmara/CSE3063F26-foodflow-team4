# UI layer

Console menus collect input, call domain model methods and present the results. They pass the active `Customer` between menus and render `Restaurant`, `Cart` and `Order` objects directly.

- `ConsoleUI` tracks the current customer and handles navigation.
- `OwnerMenu` lets a restaurant owner log in, manage the menu and handle incoming orders.
- `CourierMenu` lets a courier log in, go online or offline, pick up and deliver orders.
- `AuditLogger` writes every operation and refusal to `logs/foodflow.log`.
- `ConsoleInput` reads complete lines from the injected scanner. Menus handle cancellation, validation messages and end of input.
- `ConsoleRenderer` formats menus, cart totals, order previews and receipts.
- The root-package `App` connects repositories to the domain models, reads `--time` into the clock and manages the scanner and logger lifetimes.
