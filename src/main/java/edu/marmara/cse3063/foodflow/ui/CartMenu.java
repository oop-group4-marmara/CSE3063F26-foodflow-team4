package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Cart;
import edu.marmara.cse3063.foodflow.domain.models.Customer;

import java.io.PrintStream;
import java.util.Optional;
import java.util.OptionalInt;

final class CartMenu
{
    private final ConsoleInput input;
    private final ConsoleRenderer renderer;
    private final PrintStream output;
    private final AuditLogger logger;

    CartMenu(ConsoleInput input, ConsoleRenderer renderer, PrintStream output, AuditLogger logger)
    {
        this.input = input;
        this.renderer = renderer;
        this.output = output;
        this.logger = logger;
    }

    boolean manage(Customer customer)
    {
        while (true)
        {
            output.println();
            output.println("Cart");
            Cart cart = customer.getCart();
            try
            {
                renderer.printCart(customer);
                logger.logOperation("customer " + customer.getEmail(), "View cart", "lines " + cart.getLines().size());
            }
            catch (IllegalArgumentException | IllegalStateException refusal)
            {
                output.println("Error: " + refusal.getMessage());
                logger.logRefusal("customer " + customer.getEmail(), "View cart", refusal.getMessage());
            }
            if (cart.isEmpty()) return true;
            output.println();
            output.println("1. Change a quantity");
            output.println("2. Remove an item");
            output.println("3. Empty the cart");
            output.println("0. Back");
            output.println();
            OptionalInt choice = input.readChoice("Your choice: ", 0, 1, 2, 3);
            if (choice.isEmpty()) return false;
            if (choice.getAsInt() == 0) return true;
            if (choice.getAsInt() == 3)
            {
                cart.emptyCart();
                output.println("The cart is now empty.");
                logger.logOperation("customer " + customer.getEmail(), "Empty the cart", "");
                continue;
            }
            output.println("Enter 0 to cancel.");
            Optional<String> itemId = input.readLine("Item ID: ");
            if (itemId.isEmpty()) return false;
            if (itemId.get().strip().equals("0")) continue;
            try
            {
                if (choice.getAsInt() == 2)
                {
                    cart.changeQuantity(itemId.get(), 0);
                    output.println("The item was removed from the cart.");
                    logger.logOperation("customer " + customer.getEmail(), "Remove an item", itemId.get().strip());
                    continue;
                }
                Optional<String> quantity = input.readLine("New quantity: ");
                if (quantity.isEmpty()) return false;
                if (quantity.get().strip().equals("0")) continue;
                int amount = RestaurantMenu.parseQuantity(quantity.get());
                cart.changeQuantity(itemId.get(), amount);
                output.println("The quantity was changed.");
                logger.logOperation("customer " + customer.getEmail(), "Change a quantity",
                        itemId.get().strip() + " x " + amount);
            }
            catch (IllegalArgumentException | IllegalStateException exception)
            {
                output.println("Error: " + exception.getMessage());
                logger.logRefusal("customer " + customer.getEmail(),
                        choice.getAsInt() == 2 ? "Remove an item" : "Change a quantity", exception.getMessage());
            }
        }
    }
}
