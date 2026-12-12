package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.Order;

import java.io.PrintStream;
import java.util.Optional;

/**
 * Console menu for couriers.
 *
 * <p>As a GRASP Controller, the menu turns console input into calls on {@link Courier}; the
 * courier rules stay in the domain.
 */
public class CourierMenu
{
    private final ConsoleInput input;
    private final PrintStream output;
    private final AuditLogger logger;

    /**
     * Creates the menu.
     *
     * @param input  console input shared with the rest of the console application
     * @param output where messages are written
     * @param logger where operations and refusals are recorded
     */
    public CourierMenu(ConsoleInput input, PrintStream output, AuditLogger logger)
    {
        if (input == null || output == null || logger == null)
        {
            throw new IllegalArgumentException("Input, output and logger are required.");
        }
        this.input = input;
        this.output = output;
        this.logger = logger;
    }

    /** Logs a courier in and serves commands until the courier logs out or input ends. */
    public void run()
    {
        String courierId = prompt("Courier ID: ");
        String pin = courierId == null ? null : prompt("PIN: ");
        if (pin == null)
        {
            return;
        }
        Optional<Courier> login = Courier.authenticate(courierId, pin);
        if (login.isEmpty())
        {
            output.println("Sorry: wrong courier ID or PIN.");
            logger.logRefusal("courier " + courierId, "Log in", "wrong courier ID or PIN");
            return;
        }
        logger.logOperation(actor(login.get()), "Log in", login.get().getName());
        serve(login.get());
    }

    private void serve(Courier courier)
    {
        while (true)
        {
            printOptions(courier);
            String choice = prompt("courier " + courier.getId() + " > ");
            if (choice == null || choice.equals("0"))
            {
                return;
            }
            try
            {
                handle(courier, choice);
            }
            catch (IllegalArgumentException | IllegalStateException refusal)
            {
                output.println("Sorry: " + refusal.getMessage());
                logger.logRefusal(actor(courier), action(courier, choice), refusal.getMessage());
            }
            catch (RuntimeException failure)
            {
                output.println("Sorry: the operation could not be completed.");
                logger.logRefusal(actor(courier), action(courier, choice), "the operation could not be completed");
            }
        }
    }

    private void printOptions(Courier courier)
    {
        output.println();
        output.println(courier.getName() + " (" + (courier.isOnline() ? "online" : "offline") + ", "
                + courier.getDistrict() + ")");
        output.println("1) " + (courier.isOnline() ? "Go offline" : "Go online"));
        output.println("2) Pick up order");
        output.println("3) Deliver order");
        output.println("4) Show active order");
        output.println("0) Log out");
    }

    private void handle(Courier courier, String choice)
    {
        switch (choice)
        {
            case "1" -> toggleOnlineStatus(courier);
            case "2" -> pickUpOrder(courier);
            case "3" -> deliverOrder(courier);
            case "4" -> showActiveOrder(courier);
            default -> output.println("Unknown option.");
        }
    }

    private static String action(Courier courier, String choice)
    {
        return switch (choice)
        {
            case "1" -> courier.isOnline() ? "Go offline" : "Go online";
            case "2" -> "Pick up order";
            case "3" -> "Deliver order";
            case "4" -> "Show active order";
            default -> "Unknown option";
        };
    }

    private void toggleOnlineStatus(Courier courier)
    {
        boolean online = !courier.isOnline();
        Optional<Order> assigned = courier.setOnlineStatus(online);
        output.println("You are now " + (online ? "online." : "offline."));
        logger.logOperation(actor(courier), online ? "Go online" : "Go offline",
                assigned.map(order -> "assigned order #" + order.getOrderNumber()).orElse("no order assigned"));
        assigned.ifPresent(order -> output.println("New order assigned: #" + order.getOrderNumber() + "."));
    }

    private void pickUpOrder(Courier courier)
    {
        Integer orderId = promptInteger("Order number: ");
        if (orderId == null)
        {
            return;
        }
        courier.pickUpOrder(orderId);
        output.println("Order #" + orderId + " picked up.");
        logger.logOperation(actor(courier), "Pick up order", "#" + orderId);
    }

    private void deliverOrder(Courier courier)
    {
        Integer orderId = promptInteger("Order number: ");
        if (orderId == null)
        {
            return;
        }
        Optional<Order> next = courier.deliverOrder(orderId);
        output.println("Order #" + orderId + " delivered.");
        logger.logOperation(actor(courier), "Deliver order", "#" + orderId + ", "
                + next.map(order -> "assigned order #" + order.getOrderNumber()).orElse("no order assigned"));
        next.ifPresent(order -> output.println("New order assigned: #" + order.getOrderNumber() + "."));
    }

    private void showActiveOrder(Courier courier)
    {
        Optional<Order> job = courier.getActiveJob();
        if (job.isEmpty())
        {
            output.println("No active order.");
            return;
        }
        Order order = job.get();
        output.println("#" + order.getOrderNumber() + "  " + order.getStatus() + "  "
                + order.getRestaurant().getName() + " (" + order.getRestaurant().getDistrict() + ")  ->  "
                + order.getDeliveryAddress().street() + ", " + order.getDeliveryAddress().district());
    }

    private static String actor(Courier courier)
    {
        return "courier " + courier.getId();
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
}
