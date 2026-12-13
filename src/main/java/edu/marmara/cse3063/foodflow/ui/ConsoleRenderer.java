package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Cart;
import edu.marmara.cse3063.foodflow.domain.models.CartLine;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.OrderLine;
import edu.marmara.cse3063.foodflow.domain.models.PaymentMethod;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import edu.marmara.cse3063.foodflow.domain.models.Customer;
import java.time.Clock;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ConsoleRenderer
{
    private final PrintStream output;

    ConsoleRenderer(PrintStream output)
    {
        this.output = output;
    }

    void printHeader()
    {
        output.println("================================");
        output.println("            FOODFLOW");
    }

    void printAmount(String label, double amount)
    {
        output.println(String.format(Locale.ROOT, "%s: %.2f TL", label, amount));
    }

    void printOrderLines(List<OrderLine> lines)
    {
        for (OrderLine line : lines)
        {
            output.println(String.format(Locale.ROOT, "  %d x %s @ %.2f TL = %.2f TL", line.getQuantity(),
                    line.getItemName(), line.getUnitPrice(), line.getLineTotal()));
        }
    }

    void printReceipt(Order order)
    {
        output.println();
        output.println("================================");
        output.println("            RECEIPT");
        output.println("================================");
        output.println("Order number: " + order.getOrderNumber());
        output.println("Status: " + order.getStatus());
        printOrderSummary(order);
        output.println("================================");
    }

    void printOrderSummary(Order order)
    {
        output.println("Restaurant: " + order.getRestaurant().getName());
        printOrderLines(order.getLines());
        printAmount("Subtotal", order.getSubtotal());
        printAmount("Delivery fee", order.getDeliveryFee());
        printAmount("Total", order.getTotal());
        output.println("Delivery address: " + order.getDeliveryAddress().street() + ", "
                + order.getDeliveryAddress().district());
        output.println("Payment method: " + formatPaymentMethod(order.getPaymentMethod()));
    }

    void printCart(Customer customer)
    {
        Cart cart = customer.refreshCart();
        if (cart.isEmpty())
        {
            output.println("Your cart is empty.");
            return;
        }
        output.println("Restaurant: " + cart.getRestaurant().getName());
        for (CartLine line : cart.viewItems())
        {
            MenuItem item = line.getMenuItem();
            output.println(String.format(Locale.ROOT, "  %-8s %d x %s @ %.2f TL = %.2f TL", item.getId(),
                    line.getQuantity(), item.getName() + availability(item), item.getPrice(), line.getLineTotal()));
        }
        printAmount("Subtotal", cart.getSubtotal());
        try
        {
            double fee = customer.deliveryFeeFor(cart.getRestaurant());
            printAmount("Delivery fee", fee);
            printAmount("Total", cart.getSubtotal() + fee);
        }
        catch (IllegalArgumentException | IllegalStateException missingRoute)
        {
            output.println("Delivery fee unavailable: " + missingRoute.getMessage());
        }
    }

    private static String availability(MenuItem item)
    {
        return item.isAvailable() ? "" : " (unavailable)";
    }

    void printMenu(Restaurant restaurant)
    {
        output.println();
        output.println("Menu - " + restaurant.getName());
        Map<String, List<MenuItem>> categories = restaurant.getItemsByCategory();
        if (categories.isEmpty())
        {
            output.println("This restaurant has no menu items.");
        }
        int nameWidth = 24;
        for (List<MenuItem> items : categories.values())
        {
            for (MenuItem item : items)
            {
                nameWidth = Math.max(nameWidth, (item.getName() + availability(item)).length());
            }
        }
        String format = "  %-8s %-" + nameWidth + "s %8.2f TL";
        for (Map.Entry<String, List<MenuItem>> category : categories.entrySet())
        {
            output.println();
            output.println(category.getKey());
            for (MenuItem item : category.getValue())
            {
                output.println(String.format(Locale.ROOT, format,
                        item.getId(), item.getName() + availability(item), item.getPrice()));
            }
        }
    }

    void printRestaurantTable(List<Restaurant> restaurants, Customer customer, Clock clock)
    {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"ID", "Name", "Cuisine", "District", "Status", "Delivery fee"});
        for (Restaurant restaurant : restaurants)
        {
            String fee;
            try
            {
                fee = String.format(Locale.ROOT, "%.2f TL", customer.deliveryFeeFor(restaurant));
            }
            catch (IllegalArgumentException | IllegalStateException missingRoute)
            {
                fee = "Unknown route";
            }
            rows.add(new String[]{restaurant.getId(), restaurant.getName(), restaurant.getCuisine(),
                    restaurant.getDistrict(), restaurant.isOpen(clock) ? "Open" : "Closed", fee});
        }
        int[] widths = new int[rows.getFirst().length];
        for (String[] row : rows)
        {
            for (int column = 0; column < widths.length; column++)
            {
                widths[column] = Math.max(widths[column], row[column].length());
            }
        }
        String format = "%-" + widths[0] + "s | %-" + widths[1] + "s | %-" + widths[2]
                + "s | %-" + widths[3] + "s | %-" + widths[4] + "s | %s%n";
        for (String[] row : rows)
        {
            output.printf(Locale.ROOT, format, (Object[]) row);
        }
    }

    private static String formatPaymentMethod(PaymentMethod paymentMethod)
    {
        return paymentMethod == PaymentMethod.CASH_ON_DELIVERY ? "Cash on delivery" : paymentMethod.name();
    }
}