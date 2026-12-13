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
    private final AuditLogger logger;
    private final WelcomeMenu welcomeMenu;
    private final CustomerMenu customerMenu;
    private final PrintStream output;

    public ConsoleUI(ConsoleInput input, PrintStream output, Clock clock, AuditLogger logger)
    {
        this.output = output;
        this.logger = logger;

        input = input.withLogger(logger);
        ConsoleRenderer renderer = new ConsoleRenderer(output);
        RestaurantMenu restaurantMenu = new RestaurantMenu(input, renderer, output, clock, logger);
        CartMenu cartMenu = new CartMenu(input, renderer, output, logger);
        OrderMenu orderMenu = new OrderMenu(input, renderer, output, clock, logger);
        OwnerMenu ownerMenu = new OwnerMenu(input, output, clock, logger);
        CourierMenu courierMenu = new CourierMenu(input, output, logger);
        this.welcomeMenu = new WelcomeMenu(this::activateCustomer, ownerMenu::run, courierMenu::run,
                input, output, logger);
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
        if (activeCustomer != null)
        {
            logger.logOperation("customer " + activeCustomer.getEmail(), "Log out", "change user");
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
        logger.logOperation("console", "Exit", "session ended");
        output.println("Goodbye.");
        output.flush();
    }
}
