package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class TestDatabase
{
    private TestDatabase() {}

    public static DatabaseManager create(Path directory)
    {
        return create(directory, Map.of(), List.of());
    }

    public static DatabaseManager create(Path directory, Map<String, Restaurant> restaurants, List<Courier> couriers)
    {
        var database = new DatabaseManager(directory.resolve("foodflow.db"), Path.of("docs", "schema.sql"));
        database.initializeSchema();
        database.seedReferenceData(restaurants, couriers);
        return database;
    }
}
