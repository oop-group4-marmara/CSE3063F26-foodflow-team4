package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Customer;

import java.io.PrintStream;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

public final class ConsoleUI
{
    private final Map<String, Customer> customersWithCarts = new HashMap<>();
    private Customer activeCustomer;
    private final WelcomeMenu welcomeMenu;
    private final CustomerMenu customerMenu;
    private final PrintStream output;

    public ConsoleUI(ConsoleInput input, PrintStream output)
    {
        this.output = output;

        ConsoleRenderer renderer = new ConsoleRenderer(output);
        Clock clock = Clock.systemDefaultZone();
        RestaurantMenu restaurantMenu = new RestaurantMenu(input, renderer, output, clock);
        CartMenu cartMenu = new CartMenu(input, renderer, output);
        OrderMenu orderMenu = new OrderMenu(input, renderer, output, clock);
        this.welcomeMenu = new WelcomeMenu(this::activateCustomer, input, output);
        this.customerMenu = new CustomerMenu(restaurantMenu, cartMenu, orderMenu, input, output);
    }

    private void activateCustomer(Customer customer)
    {
        Customer customerWithCart = customersWithCarts.remove(customer.getEmail());
        activeCustomer = customerWithCart == null ? customer : customerWithCart;
    }

    void showChangeCustomerMenu()
    {
        if (activeCustomer != null && !activeCustomer.getCart().isEmpty())
        {
            customersWithCarts.put(activeCustomer.getEmail(), activeCustomer);
        }
        activeCustomer = null;
    }

    public void run()
    {
        boolean running = true;
        while (running)
        {
            running = activeCustomer != null
                    ? customerMenu.show(activeCustomer, this)
                    : welcomeMenu.show();
            output.println();
        }
        output.println("Goodbye.");
        output.flush();
    }
}
