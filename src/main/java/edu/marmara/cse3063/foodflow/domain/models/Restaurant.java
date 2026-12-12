package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class Restaurant
{
    /**
     * Represents a daily opening interval where opensAt is inclusive and closesAt is exclusive.
     * An interval with closesAt earlier than opensAt wraps past midnight into the next day.
     */
    public record OpeningHours(LocalTime opensAt, LocalTime closesAt)
    {
        public OpeningHours {
            if (opensAt.equals(closesAt)) {
                throw new IllegalArgumentException("Opening and closing times cannot be equal.");
            }
        }
    }

    private static IRestaurantRepository repository;
    private final String id;
    private String name;
    private String cuisine;
    private String city;
    private String district;
    private double deliveryFee;
    private double minimumBasket;
    private final Map<DayOfWeek, OpeningHours> openingHours;
    private final ArrayList<MenuItem> menuItems;

    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee)
    {
        this(id, name, cuisine, city, district, deliveryFee, new ArrayList<>());
    }

    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee, ArrayList<MenuItem> menuItems) //for creating a restaurant with a ready menu
    {
        this(id, name, cuisine, city, district, deliveryFee, 0.0, allDaySchedule(), menuItems);
    }

    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee,
                      double minimumBasket, Map<DayOfWeek, OpeningHours> openingHours, ArrayList<MenuItem> menuItems)
    {
        this.id = requireText(id, "id");
        setName(name);
        setCuisine(cuisine);
        setCity(city);
        setDistrict(district);
        setDeliveryFee(deliveryFee);
        setMinimumBasket(minimumBasket);

        if (openingHours == null) {
            throw new IllegalArgumentException("Opening hours cannot be null.");
        }

        this.openingHours = Map.copyOf(openingHours);
        if (menuItems == null)
        {
            throw new IllegalArgumentException("Menu items cannot be null.");
        }
        this.menuItems = new ArrayList<>(menuItems);
        for (MenuItem menuItem : this.menuItems)
        {
            if (menuItem == null)
            {
                throw new IllegalArgumentException("Menu item cannot be null.");
            }
        }
    }

    private static Map<DayOfWeek, OpeningHours> allDaySchedule() {
        Map<DayOfWeek, OpeningHours> schedule = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            schedule.put(day, new OpeningHours(LocalTime.MIN, LocalTime.MAX));
        }
        return schedule;
    }

    public static void setRepository(IRestaurantRepository restaurants)
    {
        if (restaurants == null)
        {
            throw new IllegalArgumentException("Restaurant repository cannot be null.");
        }
        repository = restaurants;
    }

    public static List<Restaurant> findAll()
    {
        return repository.findAll();
    }

    public static Restaurant findById(String id)
    {
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("Restaurant ID must not be blank.");
        }
        return repository.findById(id.strip()).orElse(null);
    }

    public static Restaurant requireById(String id)
    {
        Restaurant restaurant = findById(id);
        if (restaurant == null)
        {
            throw new IllegalArgumentException("No restaurant has the ID " + id.strip() + ".");
        }
        return restaurant;
    }

    public static List<Restaurant> filter(String cuisine, String district)
    {
        String cuisineFilter = cuisine == null ? "" : cuisine.strip();
        String districtFilter = district == null ? "" : district.strip();
        List<Restaurant> restaurants = new ArrayList<>();
        for (Restaurant restaurant : findAll())
        {
            if (containsIgnoreCase(restaurant.getCuisine(), cuisineFilter)
                    && containsIgnoreCase(restaurant.getDistrict(), districtFilter))
            {
                restaurants.add(restaurant);
            }
        }
        return restaurants;
    }

    private static boolean containsIgnoreCase(String value, String filter)
    {
        for (int offset = 0; offset <= value.length() - filter.length(); offset++)
        {
            if (value.regionMatches(true, offset, filter, 0, filter.length()))
            {
                return true;
            }
        }
        return false;
    }

    public Map<String, List<MenuItem>> getItemsByCategory()
    {
        Map<String, List<MenuItem>> categories = new LinkedHashMap<>();
        for (MenuItem item : menuItems)
        {
            categories.computeIfAbsent(item.getCategory(), category -> new ArrayList<>()).add(item);
        }
        return categories;
    }

    MenuItem requireMenuItem(String id)
    {
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("Item Id can't be null!");
        }
        String itemId = id.strip();
        return menuItems.stream().filter(item -> item.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Menu Item not found!"));
    }

    public String getId()
    {
        return id;
    }

    public String getName()
    {
        return name;
    }

    public final void setName(String name)
    {
        this.name = requireText(name, "name");
    }

    public String getCuisine()
    {
        return cuisine;
    }

    public final void setCuisine(String cuisine)
    {
        this.cuisine = requireText(cuisine, "cuisine");
    }

    /** Returns null when the restaurant's city is not supplied. */
    public String getCity()
    {
        return city;
    }

    public final void setCity(String city)
    {
        this.city = city == null ? null : requireText(city, "city");
    }

    public String getDistrict()
    {
        return district;
    }

    public final void setDistrict(String district)
    {
        this.district = requireText(district, "district");
    }

    public double getDeliveryFee()
    {
        return deliveryFee;
    }

    public final void setDeliveryFee(double deliveryFee)
    {
        if (!Double.isFinite(deliveryFee) || deliveryFee < 0.0)
        {
            throw new IllegalArgumentException("Delivery fee must be finite and non-negative.");
        }
        this.deliveryFee = deliveryFee;
    }

    public double getMinimumBasket() {
        return minimumBasket;
    }

    public final void setMinimumBasket(double minimumBasket) {
        if (!Double.isFinite(minimumBasket) || minimumBasket < 0.0) {
            throw new IllegalArgumentException("Minimum basket must be finite and non-negative.");
        }
        this.minimumBasket = minimumBasket;
    }

    public Map<DayOfWeek, OpeningHours> getOpeningHours() {
        return openingHours;
    }

    public ArrayList<MenuItem> getMenuItems()
    {
        return new ArrayList<>(menuItems);
    }

    public void addMenuItem(MenuItem menuItem)
    {
        if (menuItem == null)
        {
            throw new IllegalArgumentException("Menu item cannot be null.");
        }
        if (menuItems.stream().anyMatch(item -> item.getId().equals(menuItem.getId())))
        {
            throw new IllegalArgumentException("Duplicate menu item ID: " + menuItem.getId());
        }
        menuItems.add(menuItem);
        try
        {
            repository.save(this);
        }
        catch (RuntimeException failure)
        {
            menuItems.remove(menuItem);
            throw failure;
        }
    }

    public MenuItem addMenuItem(String name, String category, double price)
    {
        int number = menuItems.size() + 1;
        String itemId = formatItemId(number);
        var existingIds = menuItems.stream().map(MenuItem::getId).toList();
        while (existingIds.contains(itemId))
        {
            itemId = formatItemId(++number);
        }
        MenuItem item = new MenuItem(itemId, name, category, price);
        addMenuItem(item);
        return item;
    }

    private String formatItemId(int number)
    {
        return String.format(Locale.ROOT, "%s-%02d", id, number);
    }

    public void updateItemPrice(String itemId, double newPrice)
    {
        MenuItem item = requireMenuItem(itemId);
        double previousPrice = item.getPrice();
        item.setPrice(newPrice);
        try
        {
            repository.save(this);
        }
        catch (RuntimeException failure)
        {
            item.setPrice(previousPrice);
            throw failure;
        }
    }

    public void setItemAvailability(String itemId, boolean available)
    {
        MenuItem item = requireMenuItem(itemId);
        boolean previouslyAvailable = item.isAvailable();
        item.setAvailable(available);
        try
        {
            repository.save(this);
        }
        catch (RuntimeException failure)
        {
            item.setAvailable(previouslyAvailable);
            throw failure;
        }
    }

    private static String requireText(String value, String fieldName)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        return value;
    }

    /**
     * Checks whether the restaurant is open at the time provided by clock.
     * Opening times are inclusive and closing times are exclusive. A missing
     * schedule for the current day is treated as closed, except for the previous
     * day's overnight interval.
     *
     * @param clock supplies the current time and the zone used to determine the day
     * @return true if the restaurant is open; false otherwise
     * @throws IllegalArgumentException if clock is null
     */
    public boolean isOpen(Clock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("Clock cannot be null.");
        }

        var now = LocalDateTime.now(clock);
        var time = now.toLocalTime();
        var today = openingHours.get(now.getDayOfWeek());

        if (today != null) {
            if (today.closesAt().isAfter(today.opensAt())
                    && !time.isBefore(today.opensAt())
                    && time.isBefore(today.closesAt())) {
                return true;
            }

            if (today.closesAt().isBefore(today.opensAt())
                    && !time.isBefore(today.opensAt()))
            {
                return true;
            }
        }

        var yesterday = openingHours.get(now.getDayOfWeek().minus(1));
        return yesterday != null
                && yesterday.closesAt().isBefore(yesterday.opensAt())
                && time.isBefore(yesterday.closesAt());
    }
}
