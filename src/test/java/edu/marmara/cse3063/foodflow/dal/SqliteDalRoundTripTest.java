package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.OrderLine;
import edu.marmara.cse3063.foodflow.domain.models.OrderStatus;
import edu.marmara.cse3063.foodflow.domain.models.PaymentMethod;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteDalRoundTripTest {
    private static final Path SCHEMA = Path.of("docs", "schema.sql");
    private static final LocalDateTime PLACED_AT = LocalDateTime.of(2026, 12, 12, 12, 0);
    private static final Clock ACCEPTED_CLOCK = Clock.fixed(Instant.parse("2026-12-12T12:05:00Z"), ZoneOffset.UTC);

    @TempDir
    Path directory;

    private final Customer customer = new Customer("Alice", "alice@example.com", new Address("Üsküdar", "Main Street"));
    private final Restaurant restaurant = new Restaurant("R01", "Cafe", "Turkish", null, "Kadıköy", 25.0,
            new ArrayList<>(List.of(new MenuItem("M01", "Soup", "Starter", 40.0),
                    new MenuItem("M02", "Tea", "Drink", 15.0))));
    private final Map<String, Restaurant> catalog = Map.of(restaurant.getId(), restaurant);

    @BeforeEach
    void initializeDatabase() {
        try (var database = new DatabaseManager(directory.resolve("foodflow.db"), SCHEMA)) {
            database.initializeSchema();
            database.seedReferenceData(catalog, List.of(new Courier("C01", "Deniz", "Kadıköy", "0123", false, null)));
        }
    }

    @Test
    void readsCustomersOrdersMenusAndCouriersThroughFreshRepositories() {
        int orderNumber;
        try (var database = new DatabaseManager(directory.resolve("foodflow.db"), SCHEMA)) {
            var customers = new SqliteCustomerRepository(database);
            var restaurants = new SqliteRestaurantRepository(database, catalog);
            var couriers = new SqliteCourierRepository(database);
            var orders = new SqliteOrderRepository(database, customers, restaurants);

            customers.save(customer);
            var order = placedOrder();
            orders.save(order);
            orderNumber = Math.toIntExact(order.getOrderNumber());
            assertTrue(orderNumber > 0);

            order.accept(20, ACCEPTED_CLOCK);
            order.assignCourier("C01");
            order.markReady();
            orders.save(order);
            couriers.save(new Courier("C01", "Deniz", "Üsküdar", "0123", true, orderNumber));

            var storedRestaurant = restaurants.findById("R01").orElseThrow();
            var soup = storedRestaurant.getMenuItems().getFirst();
            soup.setPrice(55.0);
            soup.setAvailable(false);
            restaurants.save(storedRestaurant);
        }

        try (var database = new DatabaseManager(directory.resolve("foodflow.db"), SCHEMA)) {
            var customers = new SqliteCustomerRepository(database);
            var restaurants = new SqliteRestaurantRepository(database, catalog);
            var couriers = new SqliteCourierRepository(database);
            var orders = new SqliteOrderRepository(database, customers, restaurants);

            var savedCustomer = customers.findByEmail(" ALICE@EXAMPLE.COM ").orElseThrow();
            assertEquals(customer.getName(), savedCustomer.getName());
            assertEquals(customer.getAddress(), savedCustomer.getAddress());

            var savedMenu = restaurants.findById("R01").orElseThrow().getMenuItems();
            assertEquals(List.of("M01", "M02"), savedMenu.stream().map(MenuItem::getId).toList());
            assertEquals(55.0, savedMenu.getFirst().getPrice());
            assertFalse(savedMenu.getFirst().isAvailable());

            var savedCourier = couriers.findById("C01").orElseThrow();
            assertEquals("Üsküdar", savedCourier.getDistrict());
            assertEquals("0123", savedCourier.getPin());
            assertTrue(savedCourier.isOnline());
            assertEquals(Optional.of(orderNumber), savedCourier.getActiveOrderId());

            var savedOrder = orders.findById(orderNumber).orElseThrow();
            assertEquals(List.of((long) orderNumber), orders.loadAll().stream().map(Order::getOrderNumber).toList());
            assertEquals(customer.getEmail(), savedOrder.getCustomer().getEmail());
            assertEquals(restaurant.getId(), savedOrder.getRestaurant().getId());
            assertEquals(customer.getAddress(), savedOrder.getDeliveryAddress());
            assertEquals(PaymentMethod.CASH_ON_DELIVERY, savedOrder.getPaymentMethod());
            assertEquals(OrderStatus.READY, savedOrder.getStatus());
            assertEquals("C01", savedOrder.getCourierId());
            assertEquals(PLACED_AT, savedOrder.getPlacedAt());
            assertEquals(LocalDateTime.now(ACCEPTED_CLOCK), savedOrder.getAcceptedAt());
            assertEquals(20, savedOrder.getPreparationMinutes());
            assertEquals(List.of("Soup", "Tea"), savedOrder.getLines().stream().map(OrderLine::getItemName).toList());
            assertEquals(List.of(40.0, 15.0), savedOrder.getLines().stream().map(OrderLine::getUnitPrice).toList());
            assertEquals(List.of(2, 1), savedOrder.getLines().stream().map(OrderLine::getQuantity).toList());
            assertEquals(57.0, savedOrder.getDeliveryFee());
            assertEquals(152.0, savedOrder.getTotal());
        }
    }

    @Test
    void rollsBackOrderAndFirstLineWhenSecondLineFails() throws SQLException {
        try (var database = new DatabaseManager(directory.resolve("foodflow.db"), SCHEMA)) {
            var customers = new SqliteCustomerRepository(database);
            var orders = new SqliteOrderRepository(database, customers, new SqliteRestaurantRepository(database, catalog));
            customers.save(customer);
            try (var connection = database.openConnection(); var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TRIGGER reject_second_line BEFORE INSERT ON order_lines
                        WHEN NEW.line_number = 2
                        BEGIN
                            SELECT RAISE(ABORT, 'test rejects second line');
                        END
                        """);
            }

            var order = placedOrder();
            var failure = assertThrows(IllegalStateException.class, () -> orders.save(order));
            var sqlFailure = assertInstanceOf(SQLException.class, failure.getCause());
            assertTrue(sqlFailure.getMessage().contains("test rejects second line"));
            assertEquals(0, order.getOrderNumber());
            assertTrue(orders.loadAll().isEmpty());

            try (var connection = database.openConnection();
                 var statement = connection.prepareStatement("SELECT COUNT(*) FROM order_lines");
                 var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                assertEquals(0, rows.getInt(1));
            }
        }
    }

    private Order placedOrder() {
        var lines = new ArrayList<>(List.of(new OrderLine("Soup", 40.0, 2), new OrderLine("Tea", 15.0, 1)));
        return new Order(0, customer, restaurant, customer.getAddress(), lines, PaymentMethod.CASH_ON_DELIVERY,
                57.0, OrderStatus.PLACED, PLACED_AT, null, 0, null);
    }
}
