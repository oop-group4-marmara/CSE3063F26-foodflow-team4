package edu.marmara.cse3063.foodflow.dal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;


public class DatabaseManager
{
    
    private static final List<String> REQUIRED_TABLES =
            List.of("customers", "couriers", "menu_items", "orders", "order_lines");

    private final Path databasePath;
    private final Path schemaPath;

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

    
    public Connection openConnection() throws SQLException
    {
        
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

    private static IllegalStateException damaged(String reason)
    {
        return new IllegalStateException("The state database is damaged: " + reason + ".");
    }

    
}
