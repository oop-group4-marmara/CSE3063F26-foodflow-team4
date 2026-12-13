package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Opens SQLite connections, creates the schema and seeds the first data.
 *
 * <p>GRASP Pure Fabrication: it is not a domain concept, it only handles the database.
 */
public class DatabaseManager implements AutoCloseable
{
    private static final Path DEFAULT_DATABASE = Path.of("data", "state", "foodflow.db");
    private static final Path DEFAULT_SCHEMA = Path.of("docs", "schema.sql");
    private static final List<String> REQUIRED_TABLES =
            List.of("customers", "couriers", "menu_items", "orders", "order_lines");

    private final Path databasePath;
    private final Path schemaPath;

    /** Creates a manager for data/state/foodflow.db with docs/schema.sql. */
    public DatabaseManager()
    {
        this(DEFAULT_DATABASE, DEFAULT_SCHEMA);
    }

    /** Creates a manager for the given database and schema files. */
    public DatabaseManager(Path databasePath, Path schemaPath)
    {
        if (databasePath == null || schemaPath == null)
        {
            throw new IllegalArgumentException("Database path and schema path are required.");
        }
        this.databasePath = databasePath;
        this.schemaPath = schemaPath;
    }

    /**
     * @return true on later runs (the database file is there), false on the very first run
     */
    public boolean exists()
    {
        return Files.exists(databasePath);
    }

    /** Opens a new connection with foreign keys turned on. */
    public Connection openConnection() throws SQLException
    {
        Path folder = databasePath.toAbsolutePath().getParent();
        try
        {
            Files.createDirectories(folder);
        }
        catch (IOException exception)
        {
            throw new SQLException("Could not create the folder " + folder + ".", exception);
        }

        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databasePath);
        try (Statement statement = connection.createStatement())
        {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        catch (SQLException exception)
        {
            connection.close();
            throw exception;
        }
        return connection;
    }

    /**
     * First run only: creates every table from docs/schema.sql in one transaction.
     * If anything fails, nothing is saved (all or nothing).
     */
    public void initializeSchema()
    {
        String script;
        try
        {
            script = Files.readString(schemaPath);
        }
        catch (IOException exception)
        {
            throw new IllegalStateException("Could not read the schema file " + schemaPath + ".", exception);
        }

        try (Connection connection = openConnection(); Statement statement = connection.createStatement())
        {
            // Start one transaction: nothing is saved until commit().
            connection.setAutoCommit(false);
            try
            {
                for (String part : script.split(";"))
                {
                    String sql = part.trim();
                   
                    if (sql.isEmpty() || sql.toUpperCase(Locale.ROOT).startsWith("PRAGMA"))
                    {
                        continue;
                    }
                    statement.execute(sql);
                }
                connection.commit();
            }
            catch (SQLException exception)
            {
                
                connection.rollback();
                throw exception;
            }
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not create the database schema.", exception);
        }
    }

    /**
     * Later runs: stops startup if the database is damaged or its tables are missing (BR-18).
     */
    public void checkIntegrity()
    {
        try (Connection connection = openConnection(); Statement statement = connection.createStatement())
        {
            
            try (ResultSet rows = statement.executeQuery("PRAGMA integrity_check"))
            {
                if (!rows.next() || !"ok".equals(rows.getString(1)))
                {
                    throw damaged("integrity check failed");
                }
            }

            
            try (ResultSet rows = statement.executeQuery("PRAGMA foreign_key_check"))
            {
                if (rows.next())
                {
                    throw damaged("broken foreign key in table " + rows.getString("table"));
                }
            }

            
            List<String> found = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'"))
            {
                while (rows.next())
                {
                    found.add(rows.getString("name"));
                }
            }
            for (String table : REQUIRED_TABLES)
            {
                if (!found.contains(table))
                {
                    throw damaged("missing table " + table);
                }
            }
        }
        catch (SQLException exception)
        {
            
            throw new IllegalStateException("The state database is damaged.", exception);
        }
    }

    /** Saves the initial menu items and couriers in one transaction on the first run. */
    public void seedReferenceData(Map<String, Restaurant> restaurants, List<Courier> couriers)
    {
        if (restaurants == null || couriers == null)
        {
            throw new IllegalArgumentException("Restaurants and couriers are required.");
        }
        String insertMenuItem = "INSERT INTO menu_items (id, restaurant_id, name, category, price, available) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        String insertCourier = "INSERT INTO couriers (id, name, district, pin, online, active_order_id) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection connection = openConnection())
        {
            connection.setAutoCommit(false);
            try (PreparedStatement menuStatement = connection.prepareStatement(insertMenuItem);
                 PreparedStatement courierStatement = connection.prepareStatement(insertCourier))
            {
                for (Restaurant restaurant : restaurants.values())
                {
                    for (MenuItem item : restaurant.getMenuItems())
                    {
                        menuStatement.setString(1, item.getId());
                        menuStatement.setString(2, restaurant.getId());
                        menuStatement.setString(3, item.getName());
                        menuStatement.setString(4, item.getCategory());
                        menuStatement.setDouble(5, item.getPrice());
                        menuStatement.setInt(6, item.isAvailable() ? 1 : 0);
                        menuStatement.executeUpdate();
                    }
                }
                for (Courier courier : couriers)
                {
                    courierStatement.setString(1, courier.getId());
                    courierStatement.setString(2, courier.getName());
                    courierStatement.setString(3, courier.getDistrict());
                    courierStatement.setString(4, courier.getPin());
                    courierStatement.setInt(5, courier.isOnline() ? 1 : 0);
                    courierStatement.setObject(6, courier.getActiveOrderId().orElse(null));
                    courierStatement.executeUpdate();
                }
                connection.commit();
            }
            catch (SQLException exception)
            {
                connection.rollback();
                throw exception;
            }
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not save the reference data.", exception);
        }
    }

    @Override
    public void close()
    {
    }

    private static IllegalStateException damaged(String reason)
    {
        return new IllegalStateException("The state database is damaged: " + reason + ".");
    }

    /** Publishes the initial database only after schema creation and seeding succeed. */
    public void initializeWithReferenceData(Map<String, Restaurant> restaurants, List<Courier> couriers)
    {
        Path directory = databasePath.toAbsolutePath().getParent();
        try
        {
            Files.createDirectories(directory);
            Path pending = Files.createTempFile(directory, "foodflow-", ".tmp");
            try
            {
                DatabaseManager initial = new DatabaseManager(pending, schemaPath);
                initial.initializeSchema();
                initial.seedReferenceData(restaurants, couriers);
                initial.checkIntegrity();
                Files.move(pending, databasePath);
            }
            finally
            {
                Files.deleteIfExists(pending);
            }
        }
        catch (IOException failure)
        {
            throw new IllegalStateException("Could not initialize the state database.", failure);
        }
    }
}
