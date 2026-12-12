package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.PaymentMethod;

import java.io.PrintStream;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class OrderMenu
{
    private final ConsoleInput input;
    private final ConsoleRenderer renderer;
    private final PrintStream output;
    private final Clock clock;

    OrderMenu(ConsoleInput input, ConsoleRenderer renderer, PrintStream output, Clock clock)
    {
        this.input = input;
        this.renderer = renderer;
        this.output = output;
        this.clock = clock;
    }

    boolean place(Customer customer)
    {
        output.println();
        output.println("Place order");
        try
        {
            renderer.printOrderSummary(Order.checkout(customer));
            output.println();
            while (true)
            {
                Optional<String> answer = input.readLine("Confirm the order? (y/n): ");
                if (answer.isEmpty()) return false;
                String normalized = answer.get().strip().toLowerCase(Locale.ROOT);
                if (normalized.equals("n") || normalized.equals("no"))
                {
                    output.println("The order was not placed. Your cart is unchanged.");
                    return true;
                }
                if (normalized.equals("y") || normalized.equals("yes")) break;
                output.println("Please answer y or n.");
            }
            renderer.printReceipt(customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), clock));
        }
        catch (IllegalArgumentException | IllegalStateException exception)
        {
            output.println("Error: " + exception.getMessage());
        }
        return true;
    }

    void showOrders(Customer customer)
    {
        output.println();
        output.println("My orders");
        try
        {
            List<Order> orders = customer.getOrders();
            if (orders.isEmpty()) output.println("You have not placed any orders yet.");
            for (Order order : orders)
            {
                output.println();
                output.println("Order #" + order.getOrderNumber() + " - " + order.getRestaurant().getName()
                        + " - " + order.getStatus());
                output.println("Courier: " + (order.getCourierId() == null ? "Unassigned" : order.getCourierId()));
                renderer.printOrderLines(order.getLines());
                renderer.printAmount("Total", order.getTotal());
            }
        }
        catch (IllegalArgumentException | IllegalStateException exception)
        {
            output.println("Error: " + exception.getMessage());
        }
    }
}