package edu.marmara.cse3063.foodflow.dal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseStartupTest
{
    private static final Path SCHEMA = Path.of("docs", "schema.sql");

    @TempDir
    Path tempDir;

    private Path databaseFile;
    private DatabaseManager database;

    @BeforeEach
    void setUp()
    {
        databaseFile = tempDir.resolve("foodflow.db");
        database = new DatabaseManager(databaseFile, SCHEMA);
    }

    @Test
    void seedStoresAllMenuItemsAndOfflineCouriers() throws SQLException
    {
        JsonReferenceDataLoader loader = new JsonReferenceDataLoader(Path.of("data"));
        database.initializeSchema();

        database.seedReferenceData(loader.loadRestaurants(), loader.loadCouriers());

        assertEquals(35, count("SELECT COUNT(*) FROM menu_items"));
        assertEquals(1, count("SELECT COUNT(*) FROM menu_items WHERE id = 'R02-06' AND available = 0"));
        assertEquals(6, count("SELECT COUNT(*) FROM couriers"));
        assertEquals(0, count("SELECT COUNT(*) FROM couriers WHERE online = 1 OR active_order_id IS NOT NULL"));
        assertDoesNotThrow(() -> database.checkIntegrity());
    }

    @Test
    void failedSeedSavesNothing() throws SQLException
    {
        JsonReferenceDataLoader loader = new JsonReferenceDataLoader(Path.of("data"));
        database.initializeSchema();
        execute("INSERT INTO couriers (id, name, district, pin) VALUES ('C06', 'Taken', 'Kadıköy', '0000')");

        assertThrows(IllegalStateException.class,
                () -> database.seedReferenceData(loader.loadRestaurants(), loader.loadCouriers()));
        assertEquals(0, count("SELECT COUNT(*) FROM menu_items"));
        assertEquals(1, count("SELECT COUNT(*) FROM couriers"));
    }

    @Test
    void rejectsMissingPaths()
    {
        assertThrows(IllegalArgumentException.class, () -> new DatabaseManager(null, SCHEMA));
        assertThrows(IllegalArgumentException.class, () -> new DatabaseManager(databaseFile, null));
    }

    @Test
    void firstRunHasNoDatabaseUntilSchemaIsCreated()
    {
        assertFalse(database.exists());

        database.initializeSchema();

        assertTrue(database.exists());
    }

    @Test
    void initializeSchemaCreatesEveryTable() throws SQLException
    {
        database.initializeSchema();

        List<String> tables = tableNames();
        assertTrue(tables.containsAll(List.of("customers", "couriers", "menu_items", "orders", "order_lines")),
                "Tables found: " + tables);
    }

    @Test
    void openConnectionTurnsForeignKeysOn() throws SQLException
    {
        database.initializeSchema();

        try (Connection connection = database.openConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("PRAGMA foreign_keys"))
        {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
        }
    }

    @Test
    void validDatabasePassesIntegrityCheck()
    {
        database.initializeSchema();

        assertDoesNotThrow(() -> database.checkIntegrity());
    }

    @Test
    void missingTableIsReportedAsDamaged() throws SQLException
    {
        database.initializeSchema();
        execute("DROP TABLE order_lines");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> database.checkIntegrity());
        assertTrue(error.getMessage().contains("order_lines"), error.getMessage());
    }

    @Test
    void fileThatIsNotADatabaseIsReportedAsDamaged() throws Exception
    {
        Files.writeString(databaseFile, "this is not a database, just some text ".repeat(50));

        assertThrows(IllegalStateException.class, () -> database.checkIntegrity());
    }

    @Test
    void brokenForeignKeyIsReportedAsDamaged() throws SQLException
    {
        database.initializeSchema();
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement())
        {
            statement.execute("PRAGMA foreign_keys = OFF");
            statement.execute("INSERT INTO order_lines VALUES (999, 1, 'Ayran', 40.0, 1)");
        }

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> database.checkIntegrity());
        assertTrue(error.getMessage().contains("foreign key"), error.getMessage());
    }

    @Test
    void missingSchemaFileStopsInitialization()
    {
        DatabaseManager noSchema = new DatabaseManager(databaseFile, tempDir.resolve("missing.sql"));

        assertThrows(IllegalStateException.class, noSchema::initializeSchema);
    }

    private void execute(String sql) throws SQLException
    {
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement())
        {
            statement.execute(sql);
        }
    }

    private int count(String sql) throws SQLException
    {
        try (Connection connection = database.openConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql))
        {
            rows.next();
            return rows.getInt(1);
        }
    }

    private List<String> tableNames() throws SQLException
    {
        List<String> names = new ArrayList<>();
        try (Connection connection = database.openConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'"))
        {
            while (rows.next())
            {
                names.add(rows.getString("name"));
            }
        }
        return names;
    }

    @Test
    void failedFirstRunDoesNotLeavePartialDatabase()
    {
        var loader = new JsonReferenceDataLoader(Path.of("data"));
        var menus = loader.loadRestaurants();
        var drivers = loader.loadCouriers();
        var duplicate = List.of(drivers.getFirst(), drivers.getFirst());
        assertThrows(IllegalStateException.class, () -> database.initializeWithReferenceData(menus, duplicate));
        assertFalse(database.exists());
        database.initializeWithReferenceData(menus, drivers);
        database.checkIntegrity();
        assertThrows(IllegalStateException.class, () -> database.initializeWithReferenceData(menus, drivers));
        database.checkIntegrity();
    }
}
