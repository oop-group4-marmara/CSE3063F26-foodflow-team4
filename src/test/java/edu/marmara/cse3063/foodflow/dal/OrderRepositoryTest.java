package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.OrderStatus;
import edu.marmara.cse3063.foodflow.domain.models.PaymentMethod;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import edu.marmara.cse3063.foodflow.domain.models.District;

import static org.junit.jupiter.api.Assertions.*;

class OrderRepositoryTest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T10:00:00Z"), ZoneOffset.UTC);
    private SqliteOrderRepository repository;
    private final Customer customer = new Customer("Alice", "alice@example.com", new Address("Moda", "Main Street"));

    @BeforeEach
    void setUp(@TempDir Path directory)
    {
        var menu = new ArrayList<>(List.of(new MenuItem("M1", "Soup", "Starter", 40)));
        var restaurants = new TestRestaurantRepository(
                new Restaurant("R01", "Cafe One", "Turkish", null, "Moda", 20, menu),
                new Restaurant("R02", "Cafe Two", "Turkish", null, "Moda", 20, menu));
        var database = TestDatabase.create(directory, Map.of(), List.of(
                new Courier("C1", "Courier One", "Moda", "1234", true, null),
                new Courier("C2", "Courier Two", "Moda", "1234", true, null)));
        var customers = new SqliteCustomerRepository(database);
        customers.save(customer);
        repository = new SqliteOrderRepository(database, customers, restaurants);
        Customer.setRepositories(customers, restaurants, repository,
                new JsonDistrictRepository(Map.of("Moda", new District("Moda", Map.of(), 2.0))));
    }

    private Order place(String restaurantId)
    {
        customer.addItemToCart(restaurantId, "M1", 1, CLOCK);
        return customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), CLOCK);
    }

    private static List<Long> numbers(List<Order> orders)
    {
        return orders.stream().map(Order::getOrderNumber).toList();
    }

    @Test
    void firstSaveAssignsTheIdAndLaterSavesUpdateTheSameOrder()
    {
        Order first = place("R01");
        Order second = place("R02");
        assertEquals(1, first.getOrderNumber());
        assertEquals(2, second.getOrderNumber());

        first.cancel();
        assertEquals(OrderStatus.PLACED, repository.findById(1).orElseThrow().getStatus());
        repository.save(first);
        assertEquals(OrderStatus.CANCELLED, repository.findById(1).orElseThrow().getStatus());
        assertEquals(List.of(1L, 2L), numbers(repository.findByCustomerEmail(" ALICE@example.com ")));
        assertEquals(List.of(2L), numbers(repository.findByRestaurantId("R02")));
        assertTrue(repository.findById(3).isEmpty());
        assertTrue(repository.findByRestaurantId("unknown").isEmpty());
    }

    @Test
    void staleUpdateCannotOverwriteASavedCancellation()
    {
        Order placed = place("R01");
        Order otherCopy = repository.findById(1).orElseThrow();
        placed.cancel();
        repository.save(placed);
        otherCopy.accept(15, CLOCK);
        assertThrows(IllegalStateException.class, () -> repository.save(otherCopy));
        assertEquals(OrderStatus.CANCELLED, repository.findById(1).orElseThrow().getStatus());
    }

    @Test
    void staleCancellationCannotOverwriteASavedAcceptance()
    {
        Order placed = place("R01");
        Order otherCopy = repository.findById(1).orElseThrow();
        placed.accept(15, CLOCK);
        repository.save(placed);

        otherCopy.cancel();
        assertThrows(IllegalStateException.class, () -> repository.save(otherCopy));
        assertEquals(OrderStatus.ACCEPTED, repository.findById(1).orElseThrow().getStatus());
    }

    @Test
    void waitingOrdersIncludeOnlyUnassignedAcceptedOrReadyOrdersInAcceptanceOrder()
    {
        Order later = place("R01");
        Order earlier = place("R02");
        Order assigned = place("R02");
        place("R01");
        Order cancelled = place("R01");
        cancelled.cancel();
        repository.save(cancelled);

        later.accept(15, Clock.offset(CLOCK, Duration.ofMinutes(5)));
        repository.save(later);
        earlier.accept(10, CLOCK);
        earlier.markReady();
        repository.save(earlier);
        assigned.accept(20, CLOCK);
        assigned.assignCourier("C1");
        repository.save(assigned);
        assertEquals(List.of(2L, 1L), numbers(repository.findWaitingOrders()));

        earlier.assignCourier("C2");
        repository.save(earlier);
        assertEquals(List.of(1L), numbers(repository.findWaitingOrders()));
    }
}
