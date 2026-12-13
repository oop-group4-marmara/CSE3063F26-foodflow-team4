package edu.marmara.cse3063.foodflow.dal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.District;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.OpeningHours;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.domain.repositories.IReferenceDataLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads restaurants, districts and couriers from the JSON files in the data folder.
 *
 * <p>Implements IReferenceDataLoader (DIP), so the domain does not depend on JSON.
 */
public class JsonReferenceDataLoader implements IReferenceDataLoader
{
    public static final String RESTAURANTS_FILE_NAME = "restaurants.json";
    public static final String DISTRICTS_FILE_NAME = "districts.json";
    public static final String COURIERS_FILE_NAME = "couriers.json";

    private final Path dataDirectory;
    private final String restaurantsFileName;

    /** Creates a loader that uses the default restaurants file. */
    public JsonReferenceDataLoader(Path dataDirectory)
    {
        this(dataDirectory, RESTAURANTS_FILE_NAME);
    }

    /** Creates a loader that uses the given restaurants file name. */
    public JsonReferenceDataLoader(Path dataDirectory, String restaurantsFileName)
    {
        if (dataDirectory == null || restaurantsFileName == null || restaurantsFileName.isBlank())
        {
            throw new IllegalArgumentException("Data directory and restaurants file name are required.");
        }
        this.dataDirectory = dataDirectory;
        this.restaurantsFileName = restaurantsFileName;
    }

    @Override
    public Map<String, Restaurant> loadRestaurants()
    {
        JsonObject root = read(restaurantsFileName);
        try
        {
            Map<String, Restaurant> restaurants = new LinkedHashMap<>();
            for (JsonElement element : array(root, "restaurants"))
            {
                Restaurant restaurant = toRestaurant(object(element, "restaurant"));
                if (restaurants.putIfAbsent(restaurant.getId(), restaurant) != null)
                {
                    throw new IllegalArgumentException("Duplicate restaurant ID: " + restaurant.getId());
                }
            }
            return restaurants;
        }
        catch (RuntimeException exception)
        {
            throw invalid(restaurantsFileName, exception);
        }
    }

    @Override
    public Map<String, District> loadDistricts()
    {
        JsonObject root = read(DISTRICTS_FILE_NAME);
        try
        {
            List<String> names = new ArrayList<>();
            for (JsonElement element : array(root, "districts"))
            {
                String name = text(element, "district");
                if (names.contains(name))
                {
                    throw new IllegalArgumentException("Duplicate district: " + name);
                }
                names.add(name);
            }
            double sameDistrictKm = positive(number(root, "sameDistrictKm"), "sameDistrictKm");

            Map<String, Map<String, Double>> distances = new HashMap<>();
            for (String name : names)
            {
                distances.put(name, new HashMap<>());
            }
            for (JsonElement element : array(root, "distances"))
            {
                JsonObject pair = object(element, "distance");
                String a = text(pair.get("a"), "a");
                String b = text(pair.get("b"), "b");
                double km = positive(number(pair, "km"), "km");
                if (!names.contains(a) || !names.contains(b) || a.equals(b))
                {
                    throw new IllegalArgumentException("Invalid district pair: " + a + " - " + b);
                }
                if (distances.get(a).containsKey(b))
                {
                    throw new IllegalArgumentException("Duplicate distance: " + a + " - " + b);
                }
                distances.get(a).put(b, km);
                distances.get(b).put(a, km);
            }

            Map<String, District> districts = new LinkedHashMap<>();
            for (String name : names)
            {
                if (distances.get(name).size() != names.size() - 1)
                {
                    throw new IllegalArgumentException("Missing distances for " + name);
                }
                districts.put(name, new District(name, distances.get(name), sameDistrictKm));
            }
            return districts;
        }
        catch (RuntimeException exception)
        {
            throw invalid(DISTRICTS_FILE_NAME, exception);
        }
    }

    @Override
    public List<Courier> loadCouriers()
    {
        JsonObject root = read(COURIERS_FILE_NAME);
        try
        {
            List<Courier> couriers = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (JsonElement element : array(root, "couriers"))
            {
                JsonObject data = object(element, "courier");
                String id = text(data.get("id"), "id");
                if (ids.contains(id))
                {
                    throw new IllegalArgumentException("Duplicate courier ID: " + id);
                }
                ids.add(id);
                couriers.add(new Courier(id, text(data.get("name"), "name"), text(data.get("district"), "district"),
                        text(data.get("pin"), "pin"), false, null));
            }
            return couriers;
        }
        catch (RuntimeException exception)
        {
            throw invalid(COURIERS_FILE_NAME, exception);
        }
    }

    private Restaurant toRestaurant(JsonObject data)
    {
        ArrayList<MenuItem> menu = new ArrayList<>();
        for (JsonElement element : array(data, "menu"))
        {
            JsonObject item = object(element, "menu item");
            MenuItem menuItem = new MenuItem(text(item.get("id"), "id"), text(item.get("name"), "name"),
                    text(item.get("category"), "category"), number(item, "price"));
            if (item.has("available"))
            {
                JsonElement available = item.get("available");
                if (!available.isJsonPrimitive() || !available.getAsJsonPrimitive().isBoolean())
                {
                    throw new IllegalArgumentException("available must be true or false.");
                }
                menuItem.setAvailable(available.getAsBoolean());
            }
            menu.add(menuItem);
        }

        //used this number() since it was used below too
        double minimumBasket = nonNegative(number(data, "minimumBasket"), "minimumBasket");
        OpeningHours openingHours = parseOpeningHours(object(data.get("openingHours"), "openingHours"));
        String ownerPin = data.has("ownerPin") ? text(data.get("ownerPin"), "ownerPin") : null;

        return new Restaurant(text(data.get("id"), "id"), text(data.get("name"), "name"),
                text(data.get("cuisine"), "cuisine"), null, text(data.get("district"), "district"),
                number(data, "deliveryFee"), menu, ownerPin, minimumBasket, openingHours);
    }

    /**
     * Parses opening intervals keyed by weekday i.e "MONDAY", "TUESDAY" etc. into opening hours
     *
     * @param hoursObject JSON object mapping weekday names to "HH:MM-HH:MM" intervals
     * @return the parsed opening hours
     * @throws IllegalArgumentException if a weekday or interval value is invalid
     */
    private static OpeningHours parseOpeningHours(JsonObject hoursObject) {
        Map<DayOfWeek, OpeningHours.TimeRange> schedule = new EnumMap<>(DayOfWeek.class);
        for (Map.Entry<String, JsonElement> entry : hoursObject.entrySet()) {
            DayOfWeek day = DayOfWeek.valueOf(entry.getKey().strip().toUpperCase(Locale.ROOT));
            if (entry.getValue().isJsonNull()) {
                continue;
            }
            String[] interval = text(entry.getValue(), entry.getKey()).split("-");
            if (interval.length != 2) {
                throw new IllegalArgumentException(entry.getKey() + " must look like HH:MM-HH:MM.");
            }
            LocalTime opensAt = LocalTime.parse(interval[0].strip());
            LocalTime closesAt = LocalTime.parse(interval[1].strip());
            schedule.put(day, new OpeningHours.TimeRange(opensAt, closesAt));
        }
        return new OpeningHours(schedule);
    }


    private JsonObject read(String fileName)
    {
        Path file = dataDirectory.resolve(fileName);
        Gson gson = new GsonBuilder().setStrictness(Strictness.STRICT).create();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
        {
            return object(gson.fromJson(reader, JsonElement.class), fileName);
        }
        catch (IOException exception)
        {
            throw new UncheckedIOException("Could not read " + file + ".", exception);
        }
        catch (JsonParseException | IllegalArgumentException exception)
        {
            throw invalid(fileName, exception);
        }
    }

    private static JsonObject object(JsonElement value, String name)
    {
        if (value == null || !value.isJsonObject())
        {
            throw new IllegalArgumentException(name + " must be a JSON object.");
        }
        return value.getAsJsonObject();
    }

    private static JsonArray array(JsonObject parent, String name)
    {
        JsonElement value = parent.get(name);
        if (value == null || !value.isJsonArray())
        {
            throw new IllegalArgumentException(name + " must be a JSON array.");
        }
        return value.getAsJsonArray();
    }

    private static String text(JsonElement value, String name)
    {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank())
        {
            throw new IllegalArgumentException(name + " must be a non-empty text.");
        }
        return value.getAsString();
    }

    private static double number(JsonObject parent, String name)
    {
        JsonElement value = parent.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
        {
            throw new IllegalArgumentException(name + " must be a number.");
        }
        return value.getAsDouble();
    }

    private static double positive(double value, String name)
    {
        if (value <= 0)
        {
            throw new IllegalArgumentException(name + " must be positive.");
        }
        return value;
    }

    /**
     * Validates that a value is finite and nonnegative.
     *
     * @param value the value to validate
     * @param name the value's name for the error message
     * @return the validated value
     * @throws IllegalArgumentException if the value is negative or non-finite
     */
    private static double nonNegative(double value, String name) {
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(name + " must be non-negative.");
        }
        return value;
    }

    private UncheckedIOException invalid(String fileName, RuntimeException cause)
    {
        Path file = dataDirectory.resolve(fileName);
        return new UncheckedIOException(new IOException("Invalid data in " + file + ": " + cause.getMessage(), cause));
    }
}