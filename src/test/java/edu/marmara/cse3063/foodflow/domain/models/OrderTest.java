package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.IDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.DatabaseManager;
import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class OrderTest
{
    private static final String EMAIL = "alice@example.com";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T10:30:00Z"), ZoneOffset.UTC);
    private static final String CASH = PaymentMethod.CASH_ON_DELIVERY.name();

    private DatabaseManager database;
    private SqliteCustomerRepository customers;
    private Customer customer;
    private TestRestaurantRepository restaurants;
    private Restaurant restaurant;
    private MenuItem kebab;
    private MenuItem ayran;

    @BeforeEach
    void setUp(@TempDir Path directory) throws Exception
    {
        database = TestDatabase.create(directory);
        customers = new SqliteCustomerRepository(database);
        customer = new Customer("Alice", EMAIL, new Address("Kadıköy", "Moda Street"));
        customers.save(customer);
        kebab = new MenuItem("M1", "Adana Kebap", "Main", 180.0);
        ayran = new MenuItem("M2", "Ayran", "Drink", 25.5);
        restaurant = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 30.0,
                new ArrayList<>(List.of(kebab, ayran)));
        restaurants = new TestRestaurantRepository(restaurant);
        Customer.setRepositories(customers, restaurants,
                new SqliteOrderRepository(database, customers, restaurants), new JsonDistrictRepository(Map.of("Kadıköy", new District("Kadıköy", Map.of("Beşiktaş", 9.5), 2.0))));
    }

    private void fillCart()
    {
        customer.addItemToCart(restaurant.getId(), kebab.getId(), 2, CLOCK);
        customer.addItemToCart(restaurant.getId(), ayran.getId(), 3, CLOCK);
    }

    @Test
    @DisplayName("BR-4: an empty cart is refused and no order number is issued")
    void emptyCartIsRefused() throws Exception
    {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> customer.placeOrder(CASH, CLOCK));
        assertTrue(error.getMessage().contains("at least one menu item"));
        assertThrows(IllegalStateException.class, () -> Order.checkout(customer));

        fillCart();
        assertEquals(1, customer.placeOrder(CASH, CLOCK).getOrderNumber());
    }

    @Test
    @DisplayName("BR-4: a customer without a delivery address is refused")
    void missingAddressIsRefused() throws Exception
    {
        Customer noAddress = new Customer("Bob", "bob@example.com", new Address("Beşiktaş", "Barbaros"))
        {
            @Override
            public Address getAddress()
            {
                return null;
            }
        };
        noAddress.getCart().addItem(restaurant, kebab.getId(), 1);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> noAddress.placeOrder(CASH, CLOCK));
        assertTrue(error.getMessage().contains("delivery address"));
        assertEquals(1, noAddress.getCart().getLines().size());
    }

    @Test
    void unknownCustomerIsRefused()
    {
        assertThrows(IllegalArgumentException.class, () -> Customer.loginExisting("nobody@example.com").placeOrder(CASH, CLOCK));
        assertThrows(IllegalArgumentException.class, () -> Customer.loginExisting(" ").placeOrder(CASH, CLOCK));
        assertThrows(IllegalArgumentException.class, () -> Customer.loginExisting(null).placeOrder(CASH, CLOCK));
    }

    @Test
    @DisplayName("Preview shows the lines and amounts without placing the order or emptying the cart")
    void previewDoesNotPlaceTheOrder() throws Exception
    {
        fillCart();

        Order preview = Order.checkout(customer);

        assertEquals("Kebapçı Mehmet", preview.getRestaurant().getName());
        assertEquals(2, preview.getLines().size());
        assertEquals(436.5, preview.getSubtotal(), 1e-9);
        assertEquals(29.0, preview.getDeliveryFee(), 1e-9);
        assertEquals(465.5, preview.getTotal(), 1e-9);
        assertEquals(PaymentMethod.CASH_ON_DELIVERY, preview.getPaymentMethod());
        assertEquals(2, customer.getCart().getLines().size());
        assertEquals(OrderStatus.CHECKOUT, preview.getStatus());
        assertTrue(customer.getOrders().isEmpty());
        assertEquals(1, customer.placeOrder(CASH, CLOCK).getOrderNumber());
    }

    @Test
    @DisplayName("Placed order is PLACED, cash on delivery to the customer's address, total = subtotal + fee (BR-5, BR-6)")
    void placedOrderHasStatusPaymentAddressAndTotals() throws Exception
    {
        fillCart();

        Order order = customer.placeOrder(CASH, CLOCK);

        assertEquals(OrderStatus.PLACED, order.getStatus());
        assertEquals(LocalDateTime.of(2026, 12, 11, 10, 30), order.getPlacedAt());
        assertEquals(PaymentMethod.CASH_ON_DELIVERY, order.getPaymentMethod());
        assertEquals("Kebapçı Mehmet", order.getRestaurant().getName());
        assertEquals("Kadıköy", order.getDeliveryAddress().district());
        assertEquals("Moda Street", order.getDeliveryAddress().street());
        assertEquals(436.5, order.getSubtotal(), 1e-9);
        assertEquals(29.0, order.getDeliveryFee(), 1e-9);
        assertEquals(order.getSubtotal() + order.getDeliveryFee(), order.getTotal(), 1e-9);

        OrderLine first = order.getLines().get(0);
        assertEquals("Adana Kebap", first.getItemName());
        assertEquals(180.0, first.getUnitPrice(), 1e-9);
        assertEquals(2, first.getQuantity());
        assertEquals(360.0, first.getLineTotal(), 1e-9);
    }

    @Test
    void failedSavePreservesTheCart() throws Exception
    {
        fillCart();
        Customer.setRepositories(customers, restaurants, new SqliteOrderRepository(database, customers, restaurants)
        {
            @Override
            public void save(Order order)
            {
                throw new IllegalStateException("Save failed");
            }
        }, new JsonDistrictRepository(Map.of("Kadıköy", new District("Kadıköy", Map.of("Beşiktaş", 9.5), 2.0))));

        assertThrows(IllegalStateException.class, () -> customer.placeOrder(CASH, CLOCK));
        assertEquals(2, customer.getCart().getLines().size());
        assertSame(restaurant, customer.getCart().getRestaurant());
    }

    @Test
    @DisplayName("BR-6: order numbers are unique and increasing")
    void orderNumbersIncrease() throws Exception
    {
        fillCart();
        long first = customer.placeOrder(CASH, CLOCK).getOrderNumber();
        fillCart();
        long second = customer.placeOrder(CASH, CLOCK).getOrderNumber();

        assertTrue(second > first);
    }

    @Test
    @DisplayName("BR-7: the cart is emptied and detached from its restaurant")
    void cartIsEmptiedAfterTheOrder() throws Exception
    {
        fillCart();

        customer.placeOrder(CASH, CLOCK);

        assertTrue(customer.getCart().getLines().isEmpty());
        assertNull(customer.getCart().getRestaurant());
        assertThrows(IllegalStateException.class, () -> customer.placeOrder(CASH, CLOCK));
    }

    @Test
    @DisplayName("BR-7: a later menu change does not alter the placed order")
    void orderKeepsItsOwnCopyOfLineData() throws Exception
    {
        fillCart();
        Order order = customer.placeOrder(CASH, CLOCK);

        kebab.setName("Renamed Kebap");
        kebab.setPrice(999.0);
        restaurant.setDeliveryFee(99.0);

        assertEquals("Adana Kebap", order.getLines().get(0).getItemName());
        assertEquals(465.5, order.getTotal(), 1e-9);
    }

    @Test
    @DisplayName("BR-11: order below minimum basket is refused and leaves cart unchanged")
    void belowMinimumBasketIsRefused()
    {
        restaurant.setMinimumBasket(200.0);
        customer.addItemToCart(restaurant.getId(), kebab.getId(), 1, CLOCK);

        assertThrows(IllegalStateException.class, () -> customer.placeOrder(CASH, CLOCK));
        assertEquals(1, customer.getCart().getLines().size());
        assertTrue(customer.getOrders().isEmpty());
    }

    @Test
    @DisplayName("BR-11: order exactly at minimum basket succeeds")
    void exactlyAtMinimumBasketSucceeds()
    {
        restaurant.setMinimumBasket(180.0);
        customer.addItemToCart(restaurant.getId(), kebab.getId(), 1, CLOCK);

        Order placed = customer.placeOrder(CASH, CLOCK);
        assertEquals(OrderStatus.PLACED, placed.getStatus());
        assertTrue(customer.getCart().isEmpty());
    }

    @Test
    @DisplayName("My orders: lists only the customer's own orders, oldest first")
    void listsOnlyTheCustomersOwnOrders() throws Exception
    {
        assertTrue(customer.getOrders().isEmpty());

        fillCart();
        long first = customer.placeOrder(CASH, CLOCK).getOrderNumber();
        fillCart();
        long second = customer.placeOrder(CASH, CLOCK).getOrderNumber();

        Customer bob = new Customer("Bob", "bob@example.com", new Address("Beşiktaş", "Barbaros"));
        customers.save(bob);
        bob.getCart().addItem(restaurant, ayran.getId(), 1);
        bob.placeOrder(CASH, CLOCK);

        List<Order> orders = Customer.loginExisting(EMAIL.toUpperCase(Locale.ROOT)).getOrders();
        assertEquals(List.of(first, second), orders.stream().map(Order::getOrderNumber).toList());
        assertEquals("Kebapçı Mehmet", orders.get(0).getRestaurant().getName());
    }

    @Test
    void checkoutAndPlacementUseTheSameConfiguredDistrictFee()
    {
        fillCart();
        var districts = Map.of("Kadıköy", new District("Kadıköy", Map.of(), 2.0));

        Customer.setRepositories(customers, restaurants, new SqliteOrderRepository(database, customers, restaurants),
                new IDistrictRepository()
                {
                    @Override
                    public Optional<District> findByName(String name)
                    {
                        return Optional.ofNullable(districts.get(name));
                    }

                    @Override
                    public Map<String, District> findAllAsMap()
                    {
                        return districts;
                    }
                });

        assertEquals(29.0, Order.checkout(customer).getDeliveryFee());
        assertEquals(29.0, customer.placeOrder(CASH, CLOCK).getDeliveryFee());
    }

    @Test
    void rejectsUnsupportedPaymentBeforeAllocatingAnOrderNumber()
    {
        fillCart();

        assertThrows(IllegalArgumentException.class, () -> customer.placeOrder("CARD", CLOCK));
        assertEquals(2, customer.getCart().getLines().size());
        assertEquals(1, customer.placeOrder(CASH, CLOCK).getOrderNumber());
    }

    @Test
    void onlyTheOwnerCanCancelAPlacedOrderOnce()
    {
        fillCart();
        Order order = customer.placeOrder(CASH, CLOCK);
        int number = Math.toIntExact(order.getOrderNumber());
        Customer other = new Customer("Bob", "bob@example.com", customer.getAddress());

        assertThrows(IllegalArgumentException.class, () -> other.cancelOrder(number));
        assertEquals(OrderStatus.PLACED, customer.getOrders().getFirst().getStatus());

        customer.cancelOrder(number);

        Order cancelled = customer.getOrders().getFirst();
        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());
        assertEquals(order.getPlacedAt(), cancelled.getPlacedAt());
        assertEquals(order.getTotal(), cancelled.getTotal());
        assertThrows(IllegalStateException.class, () -> customer.cancelOrder(number));
    }

    @Test
    @DisplayName("My orders: an unknown customer is refused")
    void unknownCustomerCannotListOrders()
    {
        assertThrows(IllegalArgumentException.class, () -> Customer.loginExisting("nobody@example.com").getOrders());
        assertThrows(IllegalArgumentException.class, () -> Customer.loginExisting(" ").getOrders());
    }

    @Test
    void checkoutReloadsDetachedMenuBeforePreviewAndPlacement()
    {
        fillCart();
        MenuItem changed = new MenuItem("M1", "Adana Kebap", "Main", 220.0);
        restaurants.save(new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 30.0,
                new ArrayList<>(List.of(changed, ayran))));
        assertEquals(220.0, Order.checkout(customer).getLines().getFirst().getUnitPrice());
        changed.setAvailable(false);
        assertThrows(IllegalStateException.class, () -> customer.placeOrder(CASH, CLOCK));
        assertEquals(2, customer.getCart().getLines().size());
        assertTrue(customer.getOrders().isEmpty());
        customer.getCart().removeItem("M1");
        customer.getCart().removeItem("M1");
        assertEquals(76.5, customer.placeOrder(CASH, CLOCK).getSubtotal());
    }
}
