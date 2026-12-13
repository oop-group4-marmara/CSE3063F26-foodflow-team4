package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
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
class OrderConsoleUITest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);

    @TempDir
    Path logs;

    private static final String ADD_KEBAB_TO_CART = "1\n3\nR01\n1\nM1\n2\n0\n0\n";

    @BeforeEach
    void setUp(@TempDir Path directory)
    {
        var database = TestDatabase.create(directory);
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
        MenuItem kebab = new MenuItem("M1", "Adana Kebap", "Main", 180.0);
        Restaurant restaurant = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0,
                new ArrayList<>(List.of(kebab)));
        var restaurants = new TestRestaurantRepository(restaurant);
        Customer.setRepositories(customers, restaurants,
                new SqliteOrderRepository(database, customers, restaurants), new JsonDistrictRepository(Map.of("Kadıköy", new District("Kadıköy", Map.of(), 2.0))));
        Restaurant.setRepository(restaurants);
        customers.save(new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street")));
    }

    @Test
    void confirmedOrderPrintsReceiptAndEmptiesTheCart() throws Exception
    {
        String output = run(ADD_KEBAB_TO_CART + "3\ny\n4\n0\n");

        assertTrue(output.contains("3. Place order"));
        assertTrue(output.contains("Confirm the order? (y/n): "));
        String receipt = output.substring(output.indexOf("RECEIPT"));
        assertTrue(receipt.contains("Order number: 1"));
        assertTrue(receipt.contains("Status: PLACED"));
        assertTrue(receipt.contains("Restaurant: Kebapçı Mehmet"));
        assertTrue(receipt.contains("2 x Adana Kebap @ 180.00 TL = 360.00 TL"));
        assertTrue(receipt.contains("Subtotal: 360.00 TL"));
        assertTrue(receipt.contains("Delivery fee: 29.00 TL"));
        assertTrue(receipt.contains("Total: 389.00 TL"));
        assertTrue(receipt.contains("Delivery address: Moda Street, Kadıköy"));
        assertTrue(receipt.contains("Payment method: Cash on delivery"));
        assertTrue(receipt.contains("Your cart is empty."));
    }

    @Test
    void declinedConfirmationKeepsTheCart() throws Exception
    {
        String output = run(ADD_KEBAB_TO_CART + "3\nmaybe\nn\n4\n0\n0\n");

        assertTrue(output.contains("Please answer y or n."));
        assertTrue(output.contains("The order was not placed."));
        assertFalse(output.contains("RECEIPT"));
        String cart = output.substring(output.lastIndexOf("\nCart\n"));
        assertTrue(cart.contains("2 x Adana Kebap"));
        assertTrue(cart.contains("Subtotal: 360.00 TL"));
    }

    @Test
    void emptyCartIsReportedWithoutAskingForConfirmation()
    {
        String output = run("3\n0\n");

        assertTrue(output.contains("Error: The cart must contain at least one menu item."));
        assertFalse(output.contains("Confirm the order?"));
        assertTrue(output.contains("Goodbye."));
    }

    @Test
    void customerCanCancelPlacedOrderOnceAndSeeBothStatuses() throws Exception
    {
        String output = run(ADD_KEBAB_TO_CART + "3\ny\n5\n6\n1\n6\n1\n5\n0\n");

        assertTrue(output.contains("6. Cancel order"));
        assertTrue(output.contains("Order #1 cancelled."));
        assertTrue(output.contains("Only a PLACED order can be cancelled."));
        assertTrue(output.contains("Order #1 - Kebapçı Mehmet - CANCELLED"));
        assertTrue(output.contains("Order #1 - Kebapçı Mehmet - PLACED"));
        assertTrue(output.contains("Courier: Unassigned"));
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