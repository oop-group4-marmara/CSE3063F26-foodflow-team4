# UI layer

Console menus collect input, call domain model methods and present the results. They pass the active `Customer` between menus and render `Restaurant`, `Cart` and `Order` objects directly.

- `ConsoleUI` tracks the current customer and handles navigation.
- `ConsoleInput` reads complete lines from the injected scanner. Menus handle cancellation, validation messages and end of input.
- `ConsoleRenderer` formats menus, cart totals, order previews and receipts.
- The root-package `App` connects repositories to the domain models and manages the scanner lifetime.
