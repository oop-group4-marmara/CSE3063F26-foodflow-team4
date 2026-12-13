package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.io.PrintStream;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

final class RestaurantMenu
{
    private final ConsoleInput input;
    private final ConsoleRenderer renderer;
    private final PrintStream output;
    private final Clock clock;
    private final AuditLogger logger;

    RestaurantMenu(ConsoleInput input, ConsoleRenderer renderer, PrintStream output, Clock clock, AuditLogger logger)
    {
        this.input = input;
        this.renderer = renderer;
        this.output = output;
        this.clock = clock;
        this.logger = logger;
    }

    boolean browse(Customer customer)
    {
        String cuisine = "";
        String district = "";
        List<Restaurant> restaurants = Restaurant.findAll();
        while (true)
        {
            output.println();
            output.println("Restaurants");
            output.println("Cuisine: " + (cuisine.isEmpty() ? "All" : cuisine)
                    + " | District: " + (district.isEmpty() ? "All" : district));
            if (restaurants.isEmpty())
                output.println(cuisine.isEmpty() && district.isEmpty()
                        ? "No restaurants are available." : "No restaurants match the selected filters.");
            else renderer.printRestaurantTable(restaurants, customer, clock);
            logger.logOperation("customer " + customer.getEmail(), "Browse restaurants",
                    "count " + restaurants.size());
            output.println();
            output.println("1. Filter restaurants");
            output.println("2. Clear filters");
            output.println("3. View a menu");
            output.println("0. Back");
            output.println();
            OptionalInt choice = input.readChoice("Your choice: ", 0, 1, 2, 3);
            if (choice.isEmpty()) return false;
            if (choice.getAsInt() == 0) return true;
            if (choice.getAsInt() == 3)
            {
                if (!viewMenu(customer)) return false;
                continue;
            }
            if (choice.getAsInt() == 2)
            {
                logger.logOperation("customer " + customer.getEmail(), "Clear filters", "all restaurants");
                restaurants = Restaurant.findAll();
                cuisine = "";
                district = "";
                continue;
            }
            output.println("Leave a field blank for all values. Enter 0 to cancel.");
            Optional<String> nextCuisine = input.readLine("Cuisine: ");
            if (nextCuisine.isEmpty()) return false;
            if (nextCuisine.get().strip().equals("0")) continue;
            Optional<String> nextDistrict = input.readLine("District: ");
            if (nextDistrict.isEmpty()) return false;
            if (nextDistrict.get().strip().equals("0")) continue;
            cuisine = nextCuisine.get().strip();
            district = nextDistrict.get().strip();
            logger.logOperation("customer " + customer.getEmail(), "Filter restaurants", "apply");
            restaurants = cuisine.isEmpty() && district.isEmpty()
                    ? Restaurant.findAll()
                    : Restaurant.filter(cuisine, district);
        }
    }

    private boolean viewMenu(Customer customer)
    {
        output.println("Enter 0 to cancel.");
        Optional<String> restaurantId = input.readLine("Restaurant ID: ");
        if (restaurantId.isEmpty()) return false;
        if (restaurantId.get().strip().equals("0")) return true;
        Restaurant restaurant;
        try { restaurant = Restaurant.requireById(restaurantId.get()); }
        catch (IllegalArgumentException exception)
        {
            output.println("Error: " + exception.getMessage());
            logger.logRefusal("customer " + customer.getEmail(), "View menu", exception.getMessage());
            return true;
        }
        renderer.printMenu(restaurant);
        logger.logOperation("customer " + customer.getEmail(), "View menu", restaurant.getId());
        while (true)
        {
            output.println();
            output.println("1. Add an item to the cart");
            output.println("0. Back");
            output.println();
            OptionalInt choice = input.readChoice("Your choice: ", 0, 1);
            if (choice.isEmpty()) return false;
            if (choice.getAsInt() == 0) return true;
            if (!addToCart(customer, restaurant)) return false;
        }
    }

    private boolean addToCart(Customer customer, Restaurant restaurant)
    {
        output.println("Enter 0 to cancel.");
        Optional<String> itemId = input.readLine("Item ID: ");
        if (itemId.isEmpty()) return false;
        if (itemId.get().strip().equals("0")) return true;
        Optional<String> quantity = input.readLine("Quantity: ");
        if (quantity.isEmpty()) return false;
        if (quantity.get().strip().equals("0")) return true;
        try
        {
            int amount = parseQuantity(quantity.get());
            customer.addItemToCart(restaurant.getId(), itemId.get(), amount, clock);
            output.println("Added to the cart.");
            logger.logOperation("customer " + customer.getEmail(), "Add to cart",
                    restaurant.getId() + " " + itemId.get().strip() + " x " + amount);
            renderer.printCart(customer);
        }
        catch (IllegalArgumentException | IllegalStateException exception)
        {
            output.println("Error: " + exception.getMessage());
            logger.logRefusal("customer " + customer.getEmail(), "Add to cart", exception.getMessage());
        }
        return true;
    }

    static int parseQuantity(String text)
    {
        try { return Integer.parseInt(text.strip()); }
        catch (NumberFormatException exception)
        {
            throw new IllegalArgumentException("Quantity must be a whole number between 1 and 20.");
        }
    }
}
