package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Combines the restaurant reference catalog with menus persisted in SQLite.
 *
 * <p>GRASP Protected Variations keeps both data sources behind
 * {@link IRestaurantRepository} so domain callers can work with complete restaurants.
 */
public class SqliteRestaurantRepository implements IRestaurantRepository
{
    private static final String SELECT_MENU = """
            SELECT id, restaurant_id, name, category, price, available
            FROM menu_items
            """;
    private final DatabaseManager database;
    private Map<String, Restaurant> restaurants;
    private boolean menusLoaded;

    /**
     * Creates a repository using the default catalog file and database configuration.
     *
     * @throws IOException if the catalog file cannot be read or parsed
     */
    public SqliteRestaurantRepository() throws IOException
    {
        this(Path.of("data", JsonReferenceDataLoader.RESTAURANTS_FILE_NAME));
    }

    /**
     * Creates a repository using the supplied catalog file and default database configuration.
     *
     * @param dataFile the JSON file containing the restaurant catalog
     * @throws IOException if the catalog file cannot be read or parsed
     */
    public SqliteRestaurantRepository(Path dataFile) throws IOException
    {
        if (dataFile == null)
        {
            throw new IllegalArgumentException("Data file cannot be null.");
        }
        Path restaurantFile = dataFile.toAbsolutePath();
        database = new DatabaseManager();
        try
        {
            restaurants = new JsonReferenceDataLoader(restaurantFile.getParent(), restaurantFile.getFileName().toString())
                    .loadRestaurants();
        }
        catch (UncheckedIOException exception)
        {
            throw exception.getCause();
        }
    }

    /**
     * Creates a repository using a preloaded catalog and the supplied database.
     *
     * @param database the connection provider for menu operations
     * @param restaurants the reference catalog keyed by restaurant ID
     */
    public SqliteRestaurantRepository(DatabaseManager database, Map<String, Restaurant> restaurants)
    {
        if (database == null)
        {
            throw new IllegalArgumentException("Database cannot be null.");
        }
        this.database = database;
        this.restaurants = new LinkedHashMap<>(restaurants);
    }

    /**
     * Replaces the reference catalog and marks its menus for reload.
     *
     * @param catalog the new catalog keyed by restaurant ID
     */
    public synchronized void setCatalog(Map<String, Restaurant> catalog)
    {
        restaurants = new LinkedHashMap<>(catalog);
        menusLoaded = false;
    }

    /**
     * Loads and validates all saved menus before replacing the in-memory menu state.
     *
     * @throws IllegalStateException if a menu cannot be read or refers to an unknown restaurant
     */
    public synchronized void loadMenuItems()
    {
        Map<String, List<MenuItem>> menus = new HashMap<>();
        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(SELECT_MENU + "ORDER BY rowid");
             var rows = statement.executeQuery())
        {
            while (rows.next())
            {
                String restaurantId = rows.getString("restaurant_id");
                if (!restaurants.containsKey(restaurantId))
                {
                    throw new IllegalStateException("Menu item refers to unknown restaurant " + restaurantId + ".");
                }
                try
                {
                    menus.computeIfAbsent(restaurantId, id -> new ArrayList<>()).add(readMenuItem(rows));
                }
                catch (IllegalArgumentException exception)
                {
                    throw new IllegalStateException("Invalid menu item " + rows.getString("id") + ".", exception);
                }
            }
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not read restaurant menus.", exception);
        }

        Map<String, Restaurant> loadedRestaurants = new LinkedHashMap<>();
        for (Restaurant restaurant : restaurants.values())
        {
            loadedRestaurants.put(restaurant.getId(),
                    withMenu(restaurant, menus.getOrDefault(restaurant.getId(), List.of())));
        }
        restaurants = loadedRestaurants;
        menusLoaded = true;
    }

    /**
     * Returns copies of all catalog restaurants with their saved menus.
     *
     * @return the restaurants in catalog order with separate copies of their menu items
     * @throws IllegalStateException if the saved menus cannot be loaded
     */
    @Override
    public synchronized List<Restaurant> findAll()
    {
        if (!menusLoaded)
        {
            loadMenuItems();
        }

        List<Restaurant> result = new ArrayList<>();
        for (Restaurant restaurant : restaurants.values())
        {
            result.add(copyRestaurant(restaurant));
        }
        return result;
    }

    /**
     * Looks up a catalog restaurant by its exact ID.
     *
     * @param id the restaurant ID
     * @return a copy of the matching restaurant and its menu, or an empty result if unknown
     * @throws IllegalStateException if the saved menus cannot be loaded
     */
    @Override
    public synchronized Optional<Restaurant> findById(String id)
    {
        if (id == null)
        {
            throw new IllegalArgumentException("Id cannot be null.");
        }
        if (!restaurants.containsKey(id))
        {
            return Optional.empty();
        }
        if (!menusLoaded)
        {
            loadMenuItems();
        }
        return Optional.of(copyRestaurant(restaurants.get(id)));
    }

    /**
     * Inserts or updates the supplied menu items in one transaction.
     *
     * @param restaurant the catalog restaurant whose menu changes are being saved
     * @throws IllegalArgumentException if the restaurant is missing from the reference catalog
     * @throws IllegalStateException if a write fails or an item ID belongs to another restaurant
     */
    @Override
    public synchronized void save(Restaurant restaurant)
    {
        if (!restaurants.containsKey(restaurant.getId()))
        {
            throw new IllegalArgumentException("Unknown restaurant ID: " + restaurant.getId());
        }

        try (var connection = database.openConnection())
        {
            writeMenu(connection, restaurant);
            menusLoaded = false;
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not save menu for restaurant " + restaurant.getId() + ".", exception);
        }
    }

    private void writeMenu(Connection connection, Restaurant restaurant) throws SQLException
    {
        String sql = """
                INSERT INTO menu_items (id, restaurant_id, name, category, price, available)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    category = excluded.category,
                    price = excluded.price,
                    available = excluded.available
                WHERE menu_items.restaurant_id = excluded.restaurant_id
                """;
        connection.setAutoCommit(false);
        try
        {
            try (var statement = connection.prepareStatement(sql))
            {
                for (MenuItem item : restaurant.getMenuItems())
                {
                    statement.setString(1, item.getId());
                    statement.setString(2, restaurant.getId());
                    statement.setString(3, item.getName());
                    statement.setString(4, item.getCategory());
                    statement.setDouble(5, item.getPrice());
                    statement.setInt(6, item.isAvailable() ? 1 : 0);
                    if (statement.executeUpdate() == 0)
                    {
                        throw new IllegalStateException("Menu item ID belongs to another restaurant: " + item.getId());
                    }
                }
            }
            connection.commit();
        }
        catch (SQLException | RuntimeException failure)
        {
            try
            {
                connection.rollback();
            }
            catch (SQLException rollbackFailure)
            {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
    }

    private static MenuItem readMenuItem(ResultSet rows) throws SQLException
    {
        MenuItem item = new MenuItem(rows.getString("id"), rows.getString("name"),
                rows.getString("category"), rows.getDouble("price"));
        item.setAvailable(rows.getBoolean("available"));
        return item;
    }

    private static Restaurant copyRestaurant(Restaurant restaurant)
    {
        ArrayList<MenuItem> menu = new ArrayList<>();
        for (MenuItem item : restaurant.getMenuItems())
        {
            MenuItem copy = new MenuItem(item.getId(), item.getName(), item.getCategory(), item.getPrice());
            copy.setAvailable(item.isAvailable());
            menu.add(copy);
        }
        return withMenu(restaurant, menu);
    }

    private static Restaurant withMenu(Restaurant restaurant, List<MenuItem> menu)
    {
        return new Restaurant(restaurant.getId(), restaurant.getName(),
                restaurant.getCuisine(), restaurant.getCity(), restaurant.getDistrict(),
                restaurant.getDeliveryFee(), new ArrayList<>(menu), restaurant.getOwnerPin(),
                restaurant.getMinimumBasket(), restaurant.getOpeningHours());
    }
}
