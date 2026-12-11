package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.domain.models.Customer;

import java.io.PrintStream;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;

final class WelcomeMenu
{
    private final Consumer<Customer> onIdentified;
    private final ConsoleInput input;
    private final PrintStream output;

    WelcomeMenu(Consumer<Customer> onIdentified, ConsoleInput input, PrintStream output)
    {
        this.onIdentified = onIdentified;
        this.input = input;
        this.output = output;
    }

    boolean show()
    {
        output.println("================================");
        output.println("            FOODFLOW");
        output.println("================================");
        output.println("1. Register a new customer");
        output.println("2. Continue with an existing e-mail");
        output.println("0. Exit");
        output.println();

        OptionalInt choice = input.readChoice("Your choice: ", 0, 1, 2);
        if (choice.isEmpty() || choice.getAsInt() == 0)
        {
            return false;
        }
        return choice.getAsInt() == 1 ? registerCustomer() : loginCustomer();
    }

    private boolean registerCustomer()
    {
        output.println();
        output.println("Register a new customer");
        output.println("Enter 0 to go back.");
        String[] prompts = {"Name: ", "E-mail: ", "District: ", "Street: "};
        String[] fields = new String[prompts.length];
        try
        {
            for (int index = 0; index < prompts.length; index++)
            {
                Optional<String> value = input.readLine(prompts[index]);
                if (value.isEmpty()) return false;
                if (value.get().trim().equals("0")) return true;
                fields[index] = value.get();
                if (index == 1) Customer.validateRegistrationEmail(fields[index]);
            }
            onIdentified.accept(Customer.register(fields[0], fields[1], fields[2], fields[3]));
        }
        catch (IllegalArgumentException | IllegalStateException exception)
        {
            output.println("Error: " + exception.getMessage());
        }
        return true;
    }

    private boolean loginCustomer()
    {
        output.println();
        output.println("Continue with an existing e-mail");
        output.println("Enter 0 to go back.");
        Optional<String> email = input.readLine("E-mail: ");
        if (email.isEmpty()) return false;
        if (email.get().trim().equals("0")) return true;
        try
        {
            onIdentified.accept(Customer.loginExisting(email.get()));
        }
        catch (IllegalArgumentException | IllegalStateException exception)
        {
            output.println("Error: " + exception.getMessage());
        }
        return true;
    }
}
