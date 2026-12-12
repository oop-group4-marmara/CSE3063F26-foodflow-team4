# Domain Layer

## Purpose

Defines the application's core business models and business logic. It is used by the UI and Infrastructure layers.

## Responsibilities

- Define entities.
- Represent entity properties and relationships between entities.
- Enforce business rules, including rules related to an entity's own state.
- Define repository interfaces in `domain.repositories`.

## Dependency Rules

- Does not depend on any layer.

The UI calls Domain methods and uses Domain models directly.

Domain uses its repository interfaces to load and save data. Infrastructure implements those interfaces and handles data access.

## Naming Conventions

- Package name: `edu.marmara.cse3063.foodflow.domain`
- Use `PascalCase` for class names and `camelCase` for method and field names.
