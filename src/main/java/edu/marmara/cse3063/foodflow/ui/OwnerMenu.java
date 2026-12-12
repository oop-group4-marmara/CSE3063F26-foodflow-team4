package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.OrderLine;
import edu.marmara.cse3063.foodflow.domain.models.OrderStatus;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.io.PrintStream;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Console menu for restaurant owners (F8, F11, F16).
 */
// SOLID SRP: only console input and output; every business rule stays in the domain.
// SOLID DIP (wiring): input, output and clock are injected by the composition root.
public class OwnerMenu
{
    private final ConsoleInput input;
    private final PrintStream output;
    private final Clock clock;
    private final AuditLogger logger;

    /**
     * Creates the menu.
     *
     * @param input  console input shared with the rest of the console application
     * @param output where messages are written
     * @param clock  the application clock
     * @param logger where operations and refusals are recorded
     */
    public OwnerMenu(ConsoleInput input, PrintStream output, Clock clock, AuditLogger logger)
    {
        if (input == null || output == null || clock == null || logger == null)
        {
            throw new IllegalArgumentException("Input, output, clock and logger are required.");
        }
        this.input = input;
        this.output = output;
        this.clock = clock;
        this.logger = logger;
    }

    /** Logs an owner in and serves commands until the owner logs out or input ends. */
    public void run()
    {
        String restaurantId = prompt("Restaurant ID: ");
        String pin = restaurantId == null ? null : prompt("PIN: ");
        if (pin == null)
        {
            return;
        }
        Optional<Restaurant> login = Restaurant.authenticateOwner(restaurantId, pin);
        if (login.isEmpty())
        {
            output.println("Sorry: wrong restaurant ID or PIN.");
            logger.logRefusal("owner " + restaurantId, "Log in", "wrong restaurant ID or PIN");
            return;
        }
        logger.logOperation(actor(login.get()), "Log in", login.get().getName());
        serve(login.get());
    }

    private void serve(Restaurant restaurant)
    {
        while (true)
        {
            printOptions(restaurant);
            String choice = prompt("owner " + restaurant.getId() + " > ");
            if (choice == null || choice.equals("0"))
            {
                return;
            }
            try
            {
                handle(restaurant, choice);
            }
            catch (IllegalArgumentException | IllegalStateException refusal)
            {
                output.println("Sorry: " + refusal.getMessage());
                logger.logRefusal(actor(restaurant), action(choice), refusal.getMessage());
            }
            catch (RuntimeException failure)
            {
                // BR-9: a failure never terminates the program.
                output.println("Sorry: the operation could not be completed.");
                logger.logRefusal(actor(restaurant), action(choice), "the operation could not be completed");
            }
        }
    }

    private void printOptions(Restaurant restaurant)
    {
        output.println();
        output.println(restaurant.getName() + " (" + (restaurant.isOpen(clock) ? "open" : "closed") + ")");
        output.println("1) Show menu          5) List open orders");
        output.println("2) Add menu item      6) Accept order");
        output.println("3) Change price       7) Reject order");
        output.println("4) Set availability   8) Mark order ready");
        output.println("0) Log out");
    }

    private void handle(Restaurant restaurant, String choice)
    {
        switch (choice)
        {
            case "1" -> showMenu(restaurant);
            case "2" -> addItem(restaurant);
            case "3" -> changePrice(restaurant);
            case "4" -> setAvailability(restaurant);
            case "5" -> listOpenOrders(restaurant);
            case "6" -> acceptOrder(restaurant);
            case "7" -> rejectOrder(restaurant);
            case "8" -> markReady(restaurant);
            default -> output.println("Unknown option.");
        }
    }

    private static String action(String choice)
    {
        return switch (choice)
        {
            case "1" -> "Show menu";
            case "2" -> "Add menu item";
            case "3" -> "Change price";
            case "4" -> "Set availability";
            case "5" -> "List open orders";
            case "6" -> "Accept order";
            case "7" -> "Reject order";
            case "8" -> "Mark order ready";
            default -> "Unknown option";
        };
    }

    private static String actor(Restaurant restaurant)
    {
        return "owner " + restaurant.getId();
    }

    private void showMenu(Restaurant restaurant)
    {
        for (Map.Entry<String, List<MenuItem>> category : restaurant.getItemsByCategory().entrySet())
        {
            output.println(category.getKey());
            for (MenuItem item : category.getValue())
            {
                output.println("  " + item.getId() + "  " + item.getName() + "  " + money(item.getPrice())
                        + (item.isAvailable() ? "" : "  (unavailable)"));
            }
        }
    }

    private void addItem(Restaurant restaurant)
    {
        String name = prompt("Name: ");
        String category = name == null ? null : prompt("Category: ");
        Double price = category == null ? null : promptPrice();
        if (price == null)
        {
            return;
        }
        MenuItem item = restaurant.addMenuItem(name, category, price);
        output.println("Added " + item.getId() + " " + item.getName() + ".");
        logger.logOperation(actor(restaurant), "Add menu item", item.getId() + " " + item.getName() + " " + money(price));
    }

    private void changePrice(Restaurant restaurant)
    {
        String itemId = prompt("Item ID: ");
        Double price = itemId == null ? null : promptPrice();
        if (price == null)
        {
            return;
        }
        restaurant.updateItemPrice(itemId, price);
        output.println("Price of " + itemId + " is now " + money(price) + ".");
        logger.logOperation(actor(restaurant), "Change price", itemId + " " + money(price));
    }

    private void setAvailability(Restaurant restaurant)
    {
        String itemId = prompt("Item ID: ");
        String answer = itemId == null ? null : prompt("Available? (y/n): ");
        if (answer == null)
        {
            return;
        }
        if (!answer.equalsIgnoreCase("y") && !answer.equalsIgnoreCase("n"))
        {
            output.println("Please answer y or n.");
            return;
        }
        boolean available = answer.equalsIgnoreCase("y");
        restaurant.setItemAvailability(itemId, available);
        output.println(itemId + " is now " + (available ? "available." : "unavailable."));
        logger.logOperation(actor(restaurant), "Set availability", itemId + (available ? " available" : " unavailable"));
    }

    private void listOpenOrders(Restaurant restaurant)
    {
        List<Order> open = restaurant.getOrders().stream().filter(OwnerMenu::isOpenOrder).toList();
        if (open.isEmpty())
        {
            output.println("No open orders.");
            return;
        }
        for (Order order : open)
        {
            output.println("#" + order.getOrderNumber() + "  " + order.getStatus() + "  " + money(order.getTotal())
                    + (order.getAcceptedAt() == null ? "" : "  prep " + order.getPreparationMinutes() + " min")
                    + (order.getCourierId() == null ? "" : "  courier " + order.getCourierId()));
            for (OrderLine line : order.getLines())
            {
                output.println("    " + line.getQuantity() + " x " + line.getItemName());
            }
        }
    }

    // Display filter only: it hides finished orders and enforces no rule.
    private static boolean isOpenOrder(Order order)
    {
        OrderStatus status = order.getStatus();
        return status != OrderStatus.CHECKOUT && status != OrderStatus.DELIVERED && status != OrderStatus.REJECTED
                && status != OrderStatus.CANCELLED;
    }

    private void acceptOrder(Restaurant restaurant)
    {
        Integer orderId = promptInteger("Order number: ");
        Integer minutes = orderId == null ? null : promptInteger("Preparation time in minutes: ");
        if (minutes == null)
        {
            return;
        }
        Optional<Courier> courier = restaurant.acceptOrder(orderId, minutes, clock);
        output.println("Order #" + orderId + " accepted (ready in " + minutes + " min). "
                + courier.map(c -> "Courier " + c.getId() + " " + c.getName() + " assigned.")
                .orElse("Waiting for a free courier."));
        logger.logOperation(actor(restaurant), "Accept order", "#" + orderId + " prep " + minutes + " min, "
                + courier.map(c -> "courier " + c.getId()).orElse("waiting for a courier"));
    }

    private void rejectOrder(Restaurant restaurant)
    {
        Integer orderId = promptInteger("Order number: ");
        String reason = orderId == null ? null : prompt("Reason: ");
        if (reason == null)
        {
            return;
        }
        restaurant.rejectOrder(orderId, reason);
        output.println("Order #" + orderId + " rejected.");
        logger.logOperation(actor(restaurant), "Reject order", "#" + orderId + " " + reason);
    }

    private void markReady(Restaurant restaurant)
    {
        Integer orderId = promptInteger("Order number: ");
        if (orderId == null)
        {
            return;
        }
        restaurant.markOrderAsReady(orderId);
        output.println("Order #" + orderId + " is READY.");
        logger.logOperation(actor(restaurant), "Mark order ready", "#" + orderId);
    }

    /** Returns the trimmed line, or null when input has ended. */
    private String prompt(String label)
    {
        return input.readLine(label).map(String::strip).orElse(null);
    }

    private Integer promptInteger(String label)
    {
        String text = prompt(label);
        if (text == null)
        {
            return null;
        }
        try
        {
            return Integer.valueOf(text);
        }
        catch (NumberFormatException notANumber)
        {
            output.println("Please enter a whole number.");
            return null;
        }
    }

    private Double promptPrice()
    {
        String text = prompt("Price (TL): ");
        if (text == null)
        {
            return null;
        }
        try
        {
            return Double.valueOf(text.replace(',', '.'));
        }
        catch (NumberFormatException notANumber)
        {
            output.println("Please enter a number, for example 120.50.");
            return null;
        }
    }

    private static String money(double amount)
    {
        return String.format(Locale.ROOT, "%.2f TL", amount);
    }
}