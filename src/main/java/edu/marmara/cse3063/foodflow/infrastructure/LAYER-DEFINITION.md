# Infrastructure layer

Handles the application's data operations.

The `infrastructure` package is FoodFlow's data access layer. Classes in `infrastructure.repositories` implement the contracts defined in `domain.repositories`. Their methods accept and return domain models.

- Load data from JSON files to DB at application startup.
- Provide necesarry CRUD operations for data.

`App` constructs these repositories and supplies them to the domain models.
