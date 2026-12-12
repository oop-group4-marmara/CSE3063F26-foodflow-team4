package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import edu.marmara.cse3063.foodflow.domain.models.District;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class CartConsoleUITest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);

    @TempDir
    Path logs;

    @BeforeEach
    void setUp(@TempDir Path directory)
    {
        Restaurant kebap = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0,
                new ArrayList<>(List.of(new MenuItem("R01-01", "Lahmacun", "Main", 140.0),
                        new MenuItem("R01-05", "Ayran", "Drink", 40.0))));
        Restaurant pizza = new Restaurant("R02", "Pizza Roma", "Italian", null, "Beşiktaş", 40.0,
                new ArrayList<>(List.of(new MenuItem("R02-01", "Margherita", "Pizza", 320.0))));
        var restaurants = new TestRestaurantRepository(kebap, pizza);

        var database = TestDatabase.create(directory);
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
        customers.save(new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street")));
        Customer.setRepositories(customers, restaurants,
                new SqliteOrderRepository(database, customers, restaurants), new JsonDistrictRepository(Map.of("Kadıköy", new District("Kadıköy", Map.of(), 2.0))));
        Restaurant.setRepository(restaurants);
    }

    @Test
    void itemAddedFromTheMenuIsShownInTheCartWithTotals()
    {
        String output = run("1\n3\nR01\n1\nR01-01\n2\n0\n0\n4\n0\n0\n");

        assertTrue(output.contains("1. Add an item to the cart"));
        assertTrue(output.contains("Added to the cart."));
        assertTrue(output.contains("4. View cart"));
        assertTrue(output.contains("R01-01   2 x Lahmacun @ 140.00 TL = 280.00 TL"));
        assertTrue(output.contains("Subtotal: 280.00 TL"));
    }

    @Test
    void refusedAdditionsAreReportedAndLeaveTheCartUnchanged()
    {
        String output = run("1\n3\nR01\n1\nR01-01\n21\n1\nR01-01\ntwo\n1\nR01-01\n1\n0\n"
                + "3\nR02\n1\nR02-01\n1\n0\n0\n4\n0\n0\n");

        assertTrue(output.contains("Error: Quantity must be between 1 and 20."));
        assertTrue(output.contains("Error: Quantity must be a whole number between 1 and 20."));
        assertTrue(output.contains("Error: Adding an item from another restaurant is refused."));
        String cart = output.substring(output.lastIndexOf("\nCart\n"));
        assertTrue(cart.contains("Restaurant: Kebapçı Mehmet"));
        assertTrue(cart.contains("R01-01   1 x Lahmacun"));
        assertTrue(cart.contains("Subtotal: 140.00 TL"));
        assertFalse(cart.contains("Margherita"));
    }

    @Test
    void cartQuantityCanBeChangedAndItemsRemoved()
    {
        String output = run("1\n3\nR01\n1\nR01-01\n1\n1\nR01-05\n1\n0\n0\n"
                + "4\n1\nR01-01\n3\n1\nR01-01\n25\n2\nR01-05\n0\n0\n");

        assertTrue(output.contains("The quantity was changed."));
        assertTrue(output.contains("Error: Quantity can't be higher than 20!"));
        assertTrue(output.contains("The item was removed from the cart."));
        String cart = output.substring(output.lastIndexOf("\nCart\n"));
        assertTrue(cart.contains("R01-01   3 x Lahmacun"));
        assertFalse(cart.contains("R01-05"));
    }

    @Test
    void emptyingTheCartLeavesNothingToOrder()
    {
        String output = run("1\n3\nR01\n1\nR01-01\n1\n0\n0\n4\n3\n3\n0\n");

        assertTrue(output.contains("The cart is now empty."));
        assertTrue(output.contains("Your cart is empty."));
        assertTrue(output.contains("Error: The cart must contain at least one menu item."));
    }

    @Test
    void myOrdersListsThePlacedOrders()
    {
        String output = run("5\n1\n3\nR01\n1\nR01-01\n2\n0\n0\n3\ny\n5\n0\n");

        assertTrue(output.contains("You have not placed any orders yet."));
        assertTrue(output.contains("Order #1 - Kebapçı Mehmet - PLACED"));
        assertTrue(output.contains("Total: 309.00 TL"));
    }

    @Test
    void changingCustomerKeepsEachCartWithItsOwner()
    {
        String output = run("1\n3\nR01\n1\nR01-01\n2\n0\n0\n2\n"
                + "1\nBob Smith\nbob@example.com\nModa\nMain Street\n4\n2\n"
                + "2\nALICE@example.com\n4\n0\n0\n");

        int bob = output.indexOf("Customer: Bob Smith");
        int alice = output.indexOf("Customer: Alice", bob);
        assertTrue(bob >= 0 && alice > bob);
        assertTrue(output.substring(bob, alice).contains("Your cart is empty."));
        assertTrue(output.substring(alice).contains("2 x Lahmacun"));
    }

    private String run(String script)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Scanner scanner = new Scanner("2\nalice@example.com\n" + script);
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8))
        {
            try (AuditLogger logger = new AuditLogger(logs.resolve("foodflow.log"), CLOCK))
            {
                new ConsoleUI(new ConsoleInput(scanner, output), output, CLOCK, logger).run();
            }
        }
        return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
