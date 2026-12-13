package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCourierRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.District;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.OpeningHours;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.PaymentMethod;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class RoleConsoleUITest
{
    // 2026-11-20 is a Friday.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);

    @TempDir
    Path logs;

    private Customer customer;
    private Restaurant restaurant;
    private SqliteCourierRepository couriers;

    @BeforeEach
    void setUp(@TempDir Path directory)
    {
        var database = TestDatabase.create(directory, Map.of(),
                List.of(new Courier("C01", "Deniz", "Kadıköy", "1234", false, null)));
        var customers = new SqliteCustomerRepository(database);
        OpeningHours hours = new OpeningHours(Map.of(DayOfWeek.FRIDAY,
                new OpeningHours.TimeRange(LocalTime.of(10, 0), LocalTime.of(23, 0))));
        restaurant = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0,
                new ArrayList<>(List.of(new MenuItem("M1", "Adana Kebap", "Main", 180.0))), "1971", 0.0, hours);
        var restaurants = new TestRestaurantRepository(restaurant);
        var orders = new SqliteOrderRepository(database, customers, restaurants);
        couriers = new SqliteCourierRepository(database);
        var districts = new JsonDistrictRepository(Map.of("Kadıköy", new District("Kadıköy", Map.of(), 2.0)));

        Customer.setRepositories(customers, restaurants, orders, districts);
        Restaurant.setRepositories(restaurants, orders, couriers, districts);
        Courier.setRepositories(couriers, orders, districts);
        customer = new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street"));
        customers.save(customer);
    }

    @Test
    void welcomeMenuOffersTheOwnerAndCourierRoles()
    {
        String output = run("0\n");

        assertTrue(output.contains("3. Restaurant owner"));
        assertTrue(output.contains("4. Courier"));
    }

    @Test
    void courierLogsInGoesOnlineAndItIsLogged() throws IOException
    {
        String output = run("4\nC01\n1234\n1\n0\n0\n");

        assertTrue(output.contains("You are now online."));
        assertTrue(couriers.findById("C01").orElseThrow().isOnline());
        String log = log();
        assertTrue(log.contains("OPERATION courier C01 | Log in | Deniz"));
        assertTrue(log.contains("OPERATION courier C01 | Go online | no order assigned"));
    }

    @Test
    void wrongCourierPinIsRefusedAndLogged() throws IOException
    {
        String output = run("4\nC01\n9999\n0\n");

        assertTrue(output.contains("Sorry: wrong courier ID or PIN."));
        assertTrue(log().contains("REFUSAL courier C01 | Log in | wrong courier ID or PIN"));
    }

    @Test
    void courierWithAnOrderCannotGoOfflineAndTheRefusalIsLogged() throws IOException
    {
        couriers.save(new Courier("C01", "Deniz", "Kadıköy", "1234", true, null));
        customer.addItemToCart("R01", "M1", 1, CLOCK);
        Order order = customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), CLOCK);
        int orderId = Math.toIntExact(order.getOrderNumber());
        restaurant.acceptOrder(orderId, 15, CLOCK);

        String output = run("4\nC01\n1234\n4\n1\n0\n0\n");

        assertTrue(output.contains("#" + orderId + "  ACCEPTED  Kebapçı Mehmet (Kadıköy)  ->  Moda Street, Kadıköy"));
        assertTrue(output.contains("Sorry: Finish the active order before going offline."));
        assertTrue(log().contains("REFUSAL courier C01 | Go offline | Finish the active order before going offline."));
    }

    @Test
    void ownerLogsInFromTheWelcomeMenuAndChangesAreLogged() throws IOException
    {
        String output = run("3\nR01\n1971\n2\nLahmacun\nMain\n140\n0\n0\n");

        assertTrue(output.contains("Added "));
        String log = log();
        assertTrue(log.contains("OPERATION owner R01 | Log in | Kebapçı Mehmet"));
        assertTrue(log.contains("OPERATION owner R01 | Add menu item"));
    }

    @Test
    void customerOrderAndRefusalAreLogged() throws IOException
    {
        run("2\nalice@example.com\n3\n1\n3\nR01\n1\nM1\n1\n0\n0\n3\ny\n0\n");

        String log = log();
        assertTrue(log.contains("OPERATION customer alice@example.com | Log in | Alice"));
        assertTrue(log.contains("REFUSAL customer alice@example.com | Place order | The cart must contain at least one menu item."));
        assertTrue(log.contains("OPERATION customer alice@example.com | Add to cart | R01 M1 x 1"));
        assertTrue(log.contains("OPERATION customer alice@example.com | Place order | #1"));
    }

    private String log() throws IOException
    {
        return Files.readString(logs.resolve("foodflow.log"), StandardCharsets.UTF_8);
    }

    private String run(String script)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Scanner scanner = new Scanner(script);
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8);
             AuditLogger logger = new AuditLogger(logs.resolve("foodflow.log"), CLOCK))
        {
            new ConsoleUI(new ConsoleInput(scanner, output), output, CLOCK, logger).run();
        }
        return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void ownerWithdrawalStopsCustomerCheckoutAndKeepsCart() throws IOException
    {
        String output = run("2\nalice@example.com\n1\n3\nR01\n1\nM1\n1\n0\n0\n2\n"
                + "3\nR01\n1971\n4\nM1\nn\n0\n2\nalice@example.com\n3\n4\n0\n0\n");
        assertTrue(output.contains("Remove unavailable item M1"));
        assertTrue(output.contains("Adana Kebap (unavailable)"));
        assertTrue(customer.getOrders().isEmpty());
        assertTrue(log().contains("REFUSAL customer alice@example.com | Place order"));
    }

    @Test
    void customerAndCourierViewsAndInvalidChoicesAreLogged() throws IOException
    {
        String output = run("bad\n2\nalice@example.com\n1\n3\nR01\n1\nM1\n1\n0\n0\n4\n0\n5\n2\n"
                + "4\nC01\n1234\n4\n0\n0\n");
        assertTrue(output.contains("Open"));
        assertTrue(output.contains("Delivery fee: 29.00 TL"));
        assertTrue(output.contains("Total: 209.00 TL"));
        String log = log();
        for (String entry : List.of("Menu choice", "Browse restaurants", "View menu",
                "View cart", "My orders", "Show active order"))
        {
            assertTrue(log.contains("| " + entry + " |"), entry);
        }
    }

    @Test
    void customerCannotCancelAcceptedOrderFromConsole() throws IOException
    {
        customer.addItemToCart("R01", "M1", 1, CLOCK);
        Order order = customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), CLOCK);
        restaurant.acceptOrder(Math.toIntExact(order.getOrderNumber()), 20, CLOCK);
        String output = run("2\nalice@example.com\n6\n1\n5\n0\n");
        assertTrue(output.contains("Only a PLACED order can be cancelled."));
        assertTrue(output.contains("ACCEPTED"));
        assertTrue(log().contains("REFUSAL customer alice@example.com | Cancel order"));
    }
}
