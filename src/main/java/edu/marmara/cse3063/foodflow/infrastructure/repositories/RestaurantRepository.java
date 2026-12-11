package edu.marmara.cse3063.foodflow.infrastructure.repositories;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class RestaurantRepository implements IRestaurantRepository
{
    private final Map<String, Restaurant> restaurants;

    public RestaurantRepository() throws IOException
    {
        this(Path.of("data", "restaurants.json"));
    }

    public RestaurantRepository(Path dataFile) throws IOException
    {
        restaurants = loadRestaurants(Objects.requireNonNull(dataFile, "dataFile"));
    }

    @Override
    public ArrayList<Restaurant> findAll()
    {
        ArrayList<Restaurant> result = new ArrayList<>();
        for (Restaurant restaurant : restaurants.values())
        {
            result.add(copyWithMenu(restaurant, restaurant.getMenuItems()));
        }
        return result;
    }

    @Override
    public Restaurant getRestaurantById(String id)
    {
        Restaurant restaurant = restaurants.get(Objects.requireNonNull(id, "id"));
        return restaurant == null ? null : copyWithMenu(restaurant, restaurant.getMenuItems());
    }

    @Override
    public void save(Restaurant restaurant)
    {
        Restaurant catalogEntry = restaurants.get(restaurant.getId());
        if (catalogEntry == null)
        {
            throw new IllegalArgumentException("Unknown restaurant ID: " + restaurant.getId());
        }
        restaurants.put(restaurant.getId(), copyWithMenu(catalogEntry, restaurant.getMenuItems()));
    }

    private static Map<String, Restaurant> loadRestaurants(Path dataFile) throws IOException
    {
        Gson gson = new GsonBuilder().setStrictness(Strictness.STRICT).create();
        try (Reader reader = Files.newBufferedReader(dataFile, StandardCharsets.UTF_8))
        {
            JsonObject catalog = requireObject(gson.fromJson(reader, JsonElement.class), "catalog");
            JsonArray entries = requireArray(catalog.get("restaurants"), "restaurants");
            Map<String, Restaurant> loadedRestaurants = new LinkedHashMap<>();
            for (JsonElement entry : entries)
            {
                Restaurant restaurant = toRestaurant(requireObject(entry, "restaurant"));
                if (loadedRestaurants.putIfAbsent(restaurant.getId(), restaurant) != null)
                {
                    throw new IllegalArgumentException("Duplicate restaurant ID: " + restaurant.getId());
                }
            }
            return loadedRestaurants;
        }
        catch (RuntimeException exception)
        {
            throw new IOException("Invalid restaurant data in " + dataFile + ": " + exception.getMessage(),
                    exception);
        }
    }

    private static Restaurant toRestaurant(JsonObject data)
    {
        String id = requireString(data, "id");
        try
        {
            ArrayList<MenuItem> menuItems = new ArrayList<>();
            for (JsonElement entry : requireArray(data.get("menu"), "menu"))
            {
                JsonObject item = requireObject(entry, "menu item");
                MenuItem menuItem = new MenuItem(requireString(item, "id"), requireString(item, "name"),
                        requireString(item, "category"), requireNumber(item, "price"));
                // "available" is optional: if it is missing, the item stays available (the default).
                // If it is present, it must be a real JSON boolean (true / false), otherwise the file is invalid.
                if (item.has("available"))
                {
                    JsonElement available = item.get("available");
                    if (!available.isJsonPrimitive() || !available.getAsJsonPrimitive().isBoolean())
                    {
                        throw new IllegalArgumentException("available must be a JSON boolean.");
                    }
                    menuItem.setAvailable(available.getAsBoolean());
                }
                menuItems.add(menuItem);
            }
            // The current catalog omits city; do not invent a location for it.
            String city = data.has("city") && !data.get("city").isJsonNull()
                    ? requireString(data, "city") : null;
            return new Restaurant(id, requireString(data, "name"), requireString(data, "cuisine"), city,
                    requireString(data, "district"), requireNumber(data, "deliveryFee"), menuItems);
        }
        catch (RuntimeException exception)
        {
            throw new IllegalArgumentException("Restaurant " + id + ": " + exception.getMessage(), exception);
        }
    }

    private static Restaurant copyWithMenu(Restaurant restaurant, List<MenuItem> menu)
    {
        ArrayList<MenuItem> menuItems = new ArrayList<>();
        for (MenuItem item : menu)
        {
            MenuItem copy = new MenuItem(item.getId(), item.getName(), item.getCategory(), item.getPrice());
            copy.setAvailable(item.isAvailable());
            menuItems.add(copy);
        }
        Restaurant restaurantCopy = new Restaurant(restaurant.getId(), restaurant.getName(),
                restaurant.getCuisine(), restaurant.getCity(), restaurant.getDistrict(),
                restaurant.getDeliveryFee(), menuItems);
        return restaurantCopy;
    }

    private static JsonObject requireObject(JsonElement value, String fieldName)
    {
        if (value == null || !value.isJsonObject())
        {
            throw new IllegalArgumentException(fieldName + " must be a JSON object.");
        }
        return value.getAsJsonObject();
    }

    private static JsonArray requireArray(JsonElement value, String fieldName)
    {
        if (value == null || !value.isJsonArray())
        {
            throw new IllegalArgumentException(fieldName + " must be a JSON array.");
        }
        return value.getAsJsonArray();
    }

    private static String requireString(JsonObject data, String fieldName)
    {
        JsonElement value = data.get(fieldName);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
        {
            throw new IllegalArgumentException(fieldName + " must be a JSON string.");
        }
        return value.getAsString();
    }

    private static double requireNumber(JsonObject data, String fieldName)
    {
        JsonElement value = data.get(fieldName);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !Double.isFinite(value.getAsDouble()))
        {
            throw new IllegalArgumentException(fieldName + " must be a finite JSON number.");
        }
        return value.getAsDouble();
    }
}
