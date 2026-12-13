package edu.marmara.cse3063.foodflow.ui;

import java.io.PrintStream;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Scanner;

public final class ConsoleInput
{
    private final Scanner scanner;
    private final PrintStream output;
    private final AuditLogger logger;

    public ConsoleInput(Scanner scanner, PrintStream output)
    {
        this(scanner, output, null);
    }

    private ConsoleInput(Scanner scanner, PrintStream output, AuditLogger logger)
    {
        this.logger = logger;
        if (scanner == null || output == null)
        {
            throw new IllegalArgumentException("Scanner and output are required.");
        }
        this.scanner = scanner;
        this.output = output;
    }

    ConsoleInput withLogger(AuditLogger logger)
    {
        return new ConsoleInput(scanner, output, logger);
    }

    public Optional<String> readLine(String prompt)
    {
        output.print(prompt);
        output.flush();
        return scanner.hasNextLine() ? Optional.of(scanner.nextLine()) : Optional.empty();
    }

    public OptionalInt readChoice(String prompt, int... allowedChoices)
    {
        while (true)
        {
            Optional<String> line = readLine(prompt);
            if (line.isEmpty())
            {
                return OptionalInt.empty();
            }

            try
            {
                int choice = Integer.parseInt(line.get().trim());
                for (int allowedChoice : allowedChoices)
                {
                    if (choice == allowedChoice)
                    {
                        return OptionalInt.of(choice);
                    }
                }
            }
            catch (NumberFormatException ignored)
            {
                // Non-numeric values and unlisted choices share the same retry path.
            }
            if (logger != null)
            {
                logger.logRefusal("console", "Menu choice", "Invalid selection");
            }

            output.println("Please enter one of the available options.");
        }
    }
}
