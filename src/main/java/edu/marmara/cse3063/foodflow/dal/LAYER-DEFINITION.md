# Data access layer

Handles the application's data operations.

The `dal` package contains FoodFlow's data access layer. Repository classes implement the contracts defined in `domain.repositories`. Their methods accept and return domain models.

- Load reference data from JSON and seed the SQLite database on first startup.
- Read and write application state through JDBC.

`App` constructs these repositories and supplies them to the domain models.
