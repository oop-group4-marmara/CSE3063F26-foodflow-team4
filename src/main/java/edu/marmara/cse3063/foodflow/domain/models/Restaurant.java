package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.ICourierRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IDistrictRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * A restaurant, its menu and opening hours, and the owner's operations on them.
 */
// GRASP Creator: Restaurant contains MenuItems, so it creates them.
// SOLID DIP: it depends on repository interfaces owned by the domain; the DAL implements them.
public class Restaurant
{
    private static IRestaurantRepository repository;
    private static IOrderRepository orderRepository;
    private final String id;
    private String name;
    private String cuisine;
    private String city;
    private String district;
    private double deliveryFee;
    private final ArrayList<MenuItem> menu;
    private final String ownerPin;
    private double minBasketAmount;
    private final OpeningHours openingHours;

    /**
     * Creates a restaurant with an empty menu, no owner PIN, no minimum basket and open all day,
     * so no owner can log in.
     */
    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee)
    {
        this(id, name, cuisine, city, district, deliveryFee, new ArrayList<>());
    }

    /**
     * Creates a restaurant with a ready menu, no owner PIN, no minimum basket and open all day.
     */
    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee, ArrayList<MenuItem> menuItems) //for creating a restaurant with a ready menu
    {
        this(id, name, cuisine, city, district, deliveryFee, menuItems, null, 0.0,
                allDaySchedule());
    }

    /**
     * Creates a complete restaurant. The DAL uses this constructor.
     *
     * @param ownerPin        PIN the owner logs in with, or null to disable owner login
     * @param minBasketAmount smallest subtotal an order may have, in TL (BR-11)
     * @param openingHours    weekly schedule (BR-10)
     */
    public Restaurant(String id, String name, String cuisine, String city, String district, double deliveryFee,
                      List<MenuItem> menuItems, String ownerPin, double minBasketAmount, OpeningHours openingHours)
    {
        this.ownerPin = ownerPin == null ? null : requireText(ownerPin, "ownerPin");
        setMinimumBasket(minBasketAmount);
        if (openingHours == null)
        {
            throw new IllegalArgumentException("Opening hours cannot be null.");
        }
        this.openingHours = openingHours;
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
        this.menu = new ArrayList<>(menuItems);
        for (MenuItem menuItem : this.menu)
        {
            if (menuItem == null)
            {
                throw new IllegalArgumentException("Menu item cannot be null.");
            }
        }
    }

    /**
     * Connects the repositories used by restaurants. Called by the composition root.
     * The courier and district repositories are part of the design's signature; courier
     * selection itself is done by {@link Courier}, which holds its own references.
     */
    public static void setRepositories(IRestaurantRepository restaurantRepo, IOrderRepository orderRepo,
                                       ICourierRepository courierRepo, IDistrictRepository districtRepo)
    {
        if (orderRepo == null || courierRepo == null || districtRepo == null)
        {
            throw new IllegalArgumentException("Repositories cannot be null.");
        }
        setRepository(restaurantRepo);
        orderRepository = orderRepo;
    }

    private static OpeningHours allDaySchedule()
    {
        Map<DayOfWeek, OpeningHours.TimeRange> schedule = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values())
        {
            schedule.put(day, new OpeningHours.TimeRange(LocalTime.MIN, LocalTime.MAX));
        }
        return new OpeningHours(schedule);
    }

    /** Connects only the restaurant repository, for use cases that need nothing else. */
    public static void setRepository(IRestaurantRepository restaurants)
    {
        if (restaurants == null)
        {
            throw new IllegalArgumentException("Restaurant repository cannot be null.");
        }
        repository = restaurants;
    }

    /** @return every restaurant */
    public static List<Restaurant> findAll()
    {
        return repository.findAll();
    }

    /**
     * Finds a restaurant.
     *
     * @return the restaurant, or null if there is none
     */
    public static Restaurant findById(String id)
    {
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("Restaurant ID must not be blank.");
        }
        return repository.findById(id.strip()).orElse(null);
    }

    /**
     * Finds a restaurant that must exist.
     *
     * @throws IllegalArgumentException if there is none
     */
    public static Restaurant requireById(String id)
    {
        Restaurant restaurant = findById(id);
        if (restaurant == null)
        {
            throw new IllegalArgumentException("No restaurant has the ID " + id.strip() + ".");
        }
        return restaurant;
    }

    /**
     * Logs an owner in (F8).
     *
     * @return the owner's restaurant, or empty if the ID or PIN is wrong
     */
    // GRASP Information Expert: only the restaurant knows its owner PIN.
    public static Optional<Restaurant> authenticateOwner(String restaurantId, String pin)
    {
        if (restaurantId == null || restaurantId.isBlank() || pin == null)
        {
            return Optional.empty();
        }
        return repository.findById(restaurantId.strip())
                .filter(restaurant -> restaurant.ownerPin != null && restaurant.ownerPin.equals(pin.strip()));
    }

    /**
     * Lists restaurants whose cuisine and district contain the given texts, ignoring case.
     * A null or blank text does not restrict the result.
     */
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

    /** @return true if the restaurant is open at the clock's current moment (BR-10, F9) */
    // GRASP Information Expert: delegated to the OpeningHours this restaurant owns.
    public boolean isOpen(Clock clock)
    {
        return openingHours.isOpen(clock);
    }

    /**
     * Accepts a new order and tries to dispatch a courier (F11, F13).
     *
     * @param preparationMinutes preparation time, checked by the order (BR-13)
     * @return the assigned courier, or empty if the order waits for one (BR-15)
     * @throws IllegalArgumentException if this restaurant has no such order
     */
    // GRASP Low Coupling: Order guards its transitions and Courier picks the courier;
    // Restaurant only finds the order and delegates.
    public Optional<Courier> acceptOrder(int orderId, int preparationMinutes, Clock clock)
    {
        Order order = requireOwnOrder(orderId);
        order.accept(preparationMinutes, clock);
        // Saved before dispatch so that courier assignment sees an ACCEPTED order.
        orderRepository.save(order);
        return Courier.assignBestCourier(orderId, district);
    }

    /**
     * Rejects a new order (F11).
     *
     * @param reason why the order is rejected
     * @throws IllegalArgumentException if this restaurant has no such order
     */
    public void rejectOrder(int orderId, String reason)
    {
        Order order = requireOwnOrder(orderId);
        order.reject(reason);
        orderRepository.save(order);
    }

    /**
     * Marks an accepted order as ready for pick-up (F11).
     *
     * @throws IllegalArgumentException if this restaurant has no such order
     */
    public void markOrderAsReady(int orderId)
    {
        Order order = requireOwnOrder(orderId);
        order.markReady();
        orderRepository.save(order);
    }

    /** @return all orders placed at this restaurant */
    public List<Order> getOrders()
    {
        return orderRepository.findByRestaurantId(id);
    }

    // An owner may act only on orders of their own restaurant.
    private Order requireOwnOrder(int orderId)
    {
        return orderRepository.findById(orderId)
                .filter(order -> id.equals(order.getRestaurant().getId()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Restaurant " + id + " has no order #" + orderId + "."));
    }

    /** @return the menu grouped by category, in catalog order */
    public Map<String, List<MenuItem>> getItemsByCategory()
    {
        Map<String, List<MenuItem>> categories = new LinkedHashMap<>();
        for (MenuItem item : menu)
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
        return menu.stream().filter(item -> item.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Menu Item not found!"));
    }

    /** @return the restaurant ID */
    public String getId()
    {
        return id;
    }

    /** @return the name */
    public String getName()
    {
        return name;
    }

    /** Renames the restaurant. */
    public final void setName(String name)
    {
        this.name = requireText(name, "name");
    }

    /** @return the cuisine */
    public String getCuisine()
    {
        return cuisine;
    }

    /** Changes the cuisine. */
    public final void setCuisine(String cuisine)
    {
        this.cuisine = requireText(cuisine, "cuisine");
    }

    /** Returns null when the restaurant's city is not supplied. */
    public String getCity()
    {
        return city;
    }

    /** Changes the city; null means not supplied. */
    public final void setCity(String city)
    {
        this.city = city == null ? null : requireText(city, "city");
    }

    /** @return the district */
    public String getDistrict()
    {
        return district;
    }

    /** Changes the district. */
    public final void setDistrict(String district)
    {
        this.district = requireText(district, "district");
    }

    /** @return the flat fee of Iteration 1; BR-12 replaces it */
    public double getDeliveryFee()
    {
        return deliveryFee;
    }

    /** Changes the flat delivery fee. */
    public final void setDeliveryFee(double deliveryFee)
    {
        if (!Double.isFinite(deliveryFee) || deliveryFee < 0.0)
        {
            throw new IllegalArgumentException("Delivery fee must be finite and non-negative.");
        }
        this.deliveryFee = deliveryFee;
    }

    /** Returns the minimum basket amount. */
    public double getMinimumBasket()
    {
        return minBasketAmount;
    }

    /** Changes the minimum basket amount. */
    public final void setMinimumBasket(double minimumBasket)
    {
        if (!Double.isFinite(minimumBasket) || minimumBasket < 0.0)
        {
            throw new IllegalArgumentException("Minimum basket must be finite and non-negative.");
        }
        this.minBasketAmount = minimumBasket;
    }

    /** @return the weekly schedule */
    public OpeningHours getOpeningHours()
    {
        return openingHours;
    }

    /** @return the owner's PIN, or null; needed by the DAL to store the restaurant */
    public String getOwnerPin()
    {
        return ownerPin;
    }

    /** @return a copy of the menu */
    public ArrayList<MenuItem> getMenuItems()
    {
        return new ArrayList<>(menu);
    }

    /**
     * Adds an item and saves the restaurant; the menu is unchanged if saving fails.
     *
     * @throws IllegalArgumentException if the item is null or its ID is taken
     */
    public void addMenuItem(MenuItem menuItem)
    {
        if (menuItem == null)
        {
            throw new IllegalArgumentException("Menu item cannot be null.");
        }
        if (menu.stream().anyMatch(item -> item.getId().equals(menuItem.getId())))
        {
            throw new IllegalArgumentException("Duplicate menu item ID: " + menuItem.getId());
        }
        menu.add(menuItem);
        try
        {
            repository.save(this);
        }
        catch (RuntimeException failure)
        {
            menu.remove(menuItem);
            throw failure;
        }
    }

    /**
     * Creates an item with the next free ID, adds it and saves the restaurant (F8).
     *
     * @return the new item
     */
    public MenuItem addMenuItem(String name, String category, double price)
    {
        int number = menu.size() + 1;
        String itemId = formatItemId(number);
        var existingIds = menu.stream().map(MenuItem::getId).toList();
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

    /** Changes an item's price and saves; the old price returns if saving fails (F8). */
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

    /** Marks an item available or unavailable and saves (F8, BR-17). */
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