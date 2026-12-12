package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.dal.DatabaseManager;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCourierRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistrictAndDispatchTest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);

    private final District kadikoy = new District("Kadıköy", Map.of("Üsküdar", 5.2, "Beşiktaş", 9.5), 2.0);
    private final District uskudar = new District("Üsküdar", Map.of("Kadıköy", 5.2, "Beşiktaş", 7.0), 2.0);
    private final District besiktas = new District("Beşiktaş", Map.of("Kadıköy", 9.5, "Üsküdar", 7.0), 2.0);

    @TempDir
    Path tempDir;

    private Customer customer;
    private SqliteOrderRepository orders;
    private SqliteCourierRepository couriers;

    @Test
    void distanceInsideOneDistrictIsSameDistrictKm()
    {
        assertEquals(2.0, kadikoy.getDistanceTo("Kadıköy"));
    }

    @Test
    void distanceIsTheSameInBothDirections()
    {
        assertEquals(5.2, kadikoy.getDistanceTo("Üsküdar"));
        assertEquals(5.2, uskudar.getDistanceTo("Kadıköy"));
    }

    @Test
    void deliveryFeesMatchTheWorkedExamples()
    {
        assertEquals(29.0, kadikoy.calculateDeliveryFeeTo("Kadıköy"));
        assertEquals(57.0, uskudar.calculateDeliveryFeeTo("Kadıköy"));
        assertEquals(85.0, besiktas.calculateDeliveryFeeTo("Kadıköy"));
    }

    @Test
    void unknownDistrictIsRefused()
    {
        assertThrows(IllegalArgumentException.class, () -> kadikoy.getDistanceTo("Atlantis"));
    }

    @Test
    void nearestFreeOnlineCourierIsAssigned()
    {
        start(courier("C02", "Beşiktaş", true), courier("C03", "Üsküdar", true));
        int orderId = acceptedOrder();

        Optional<Courier> assigned = Courier.assignBestCourier(orderId, "Kadıköy");

        assertEquals("C03", assigned.orElseThrow().getId());
        assertEquals("C03", orders.findById(orderId).orElseThrow().getCourierId());
        assertEquals(Optional.of(orderId), couriers.findById("C03").orElseThrow().getActiveOrderId());
    }

    @Test
    void tieGoesToTheLowestCourierId()
    {
        start(courier("C06", "Kadıköy", true), courier("C01", "Kadıköy", true));
        int orderId = acceptedOrder();

        assertEquals("C01", Courier.assignBestCourier(orderId, "Kadıköy").orElseThrow().getId());
    }

    @Test
    void offlineAndBusyCouriersAreSkipped()
    {
        start(courier("C01", "Kadıköy", false), courier("C02", "Kadıköy", true), courier("C03", "Beşiktaş", true));
        int firstOrder = acceptedOrder();
        int secondOrder = acceptedOrder();

        assertEquals("C02", Courier.assignBestCourier(firstOrder, "Kadıköy").orElseThrow().getId());
        assertEquals("C03", Courier.assignBestCourier(secondOrder, "Kadıköy").orElseThrow().getId());
    }

    @Test
    void orderWaitsWhenNoCourierIsFree()
    {
        start(courier("C01", "Kadıköy", false));
        int orderId = acceptedOrder();

        Optional<Courier> assigned = Courier.assignBestCourier(orderId, "Kadıköy");

        assertTrue(assigned.isEmpty());
        Order order = orders.findById(orderId).orElseThrow();
        assertEquals(OrderStatus.ACCEPTED, order.getStatus());
        assertTrue(order.isWaitingForCourier());
    }

    private void start(Courier... startCouriers)
    {
        Restaurant restaurant = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0,
                new ArrayList<>(List.of(new MenuItem("M1", "Lahmacun", "Main", 140.0))));
        TestRestaurantRepository restaurants = new TestRestaurantRepository(restaurant);
        DatabaseManager database = TestDatabase.create(tempDir, Map.of(), List.of(startCouriers));
        JsonDistrictRepository districts = new JsonDistrictRepository(
                Map.of(kadikoy.name(), kadikoy, uskudar.name(), uskudar, besiktas.name(), besiktas));

        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
        customer = new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street"));
        customers.save(customer);
        orders = new SqliteOrderRepository(database, customers, restaurants);
        couriers = new SqliteCourierRepository(database);

        Customer.setRepositories(customers, restaurants, orders, districts);
        Courier.setRepositories(couriers, orders, districts);
    }

    private int acceptedOrder()
    {
        customer.addItemToCart("R01", "M1", 2, CLOCK);
        Order order = customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), CLOCK);
        order.accept(15, CLOCK);
        orders.save(order);
        return Math.toIntExact(order.getOrderNumber());
    }

    private static Courier courier(String id, String district, boolean online)
    {
        return new Courier(id, "Courier " + id, district, "1234", online, null);
    }
}
