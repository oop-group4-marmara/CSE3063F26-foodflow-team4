package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class Restaurant
{
    private static IRestaurantRepository repository;
    private final String id;
    private String name;
    private String cuisine;
    private String city;
    private String district;
    private double deliveryFee;
    private final ArrayList<MenuItem> menuItems;

    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee)
    {
        this(id, name, cuisine, city, district, deliveryFee, new ArrayList<>());
    }

    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee, ArrayList<MenuItem> menuItems) //for creating a restaurant with a ready menu
    {
        this.id = requireText(id, "id");
        setName(name);
        setCuisine(cuisine);
        setCity(city);
        setDistrict(district);
        setDeliveryFee(deliveryFee);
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
}
