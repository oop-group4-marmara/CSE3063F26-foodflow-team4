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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourierTest
{
    private static final Clock EARLY = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);
    private static final Clock LATE = Clock.fixed(Instant.parse("2026-11-20T18:45:00Z"), ZoneOffset.UTC);

    private final District kadikoy = new District("Kadıköy", Map.of("Üsküdar", 5.2), 2.0);
    private final District uskudar = new District("Üsküdar", Map.of("Kadıköy", 5.2), 2.0);

    @TempDir
    Path tempDir;

    private DatabaseManager database;
    private Customer customer;
    private SqliteOrderRepository orders;
    private SqliteCourierRepository couriers;

    @Test
    void courierLogsInWithIdAndPin()
    {
        start(courier("C01", "Üsküdar", false));

        assertEquals("C01", Courier.authenticate("C01", "1234").orElseThrow().getId());
        assertTrue(Courier.authenticate("C01", "9999").isEmpty());
        assertTrue(Courier.authenticate("C99", "1234").isEmpty());
    }

    @Test
    void goingOnlineAndOfflineIsSaved()
    {
        start(courier("C01", "Üsküdar", false));

        assertTrue(login("C01").setOnlineStatus(true).isEmpty());
        assertTrue(login("C01").isOnline());

        login("C01").setOnlineStatus(false);
        assertFalse(login("C01").isOnline());
    }

    @Test
    void courierWithAJobCannotGoOffline()
    {
        start(courier("C01", "Üsküdar", true));
        int orderId = acceptedOrder(EARLY);
        Courier.assignBestCourier(orderId, "Kadıköy");

        Courier courier = login("C01");
        assertThrows(IllegalStateException.class, () -> courier.setOnlineStatus(false));
        assertTrue(login("C01").isOnline());
    }

    @Test
    void courierWithAJobCannotBeAssignedAnother()
    {
        start(courier("C01", "Üsküdar", true));
        int first = acceptedOrder(EARLY);
        Courier.assignBestCourier(first, "Kadıköy");
        int second = acceptedOrder(LATE);

        Courier courier = login("C01");
        Order other = orders.findById(second).orElseThrow();
        assertThrows(IllegalStateException.class, () -> courier.getAssignedTo(other));
        assertTrue(Courier.assignBestCourier(second, "Kadıköy").isEmpty());
        assertEquals(Optional.of(first), login("C01").getActiveOrderId());
    }

    @Test
    void offlineCourierCannotBeAssigned()
    {
        start(courier("C01", "Üsküdar", false));
        Order order = orders.findById(acceptedOrder(EARLY)).orElseThrow();

        assertThrows(IllegalStateException.class, () -> login("C01").getAssignedTo(order));
    }

    @Test
    void onlyTheAssignedCourierCanPickUp()
    {
        start(courier("C01", "Üsküdar", true), courier("C02", "Üsküdar", true));
        int orderId = readyOrderFor("C01");
        int otherJob = acceptedOrder(LATE);
        assertEquals("C02", Courier.assignBestCourier(otherJob, "Kadıköy").orElseThrow().getId());

        Courier other = login("C02");
        assertThrows(IllegalStateException.class, () -> other.pickUpOrder(orderId));
        assertEquals(OrderStatus.READY, orders.findById(orderId).orElseThrow().getStatus());
    }

    @Test
    void courierWithoutAJobHasNothingToPickUp()
    {
        start(courier("C01", "Üsküdar", true));

        assertThrows(IllegalStateException.class, () -> login("C01").pickUpOrder(1));
    }

    @Test
    void pickUpRequiresReady()
    {
        start(courier("C01", "Üsküdar", true));
        int orderId = acceptedOrder(EARLY);
        Courier.assignBestCourier(orderId, "Kadıköy");

        assertThrows(IllegalStateException.class, () -> login("C01").pickUpOrder(orderId));
        assertEquals(OrderStatus.ACCEPTED, orders.findById(orderId).orElseThrow().getStatus());
    }

    @Test
    void deliveryRequiresPickUp()
    {
        start(courier("C01", "Üsküdar", true));
        int orderId = readyOrderFor("C01");

        assertThrows(IllegalStateException.class, () -> login("C01").deliverOrder(orderId));
        assertEquals(OrderStatus.READY, orders.findById(orderId).orElseThrow().getStatus());
    }

    @Test
    void pickUpAndDeliverCompleteTheJob()
    {
        start(courier("C01", "Üsküdar", true));
        int orderId = readyOrderFor("C01");

        assertEquals(orderId, orderNumber(login("C01").getActiveJob().orElseThrow()));

        login("C01").pickUpOrder(orderId);
        assertEquals(OrderStatus.PICKED_UP, orders.findById(orderId).orElseThrow().getStatus());

        Optional<Order> next = login("C01").deliverOrder(orderId);

        assertTrue(next.isEmpty());
        assertEquals(OrderStatus.DELIVERED, orders.findById(orderId).orElseThrow().getStatus());
        Courier courier = login("C01");
        assertTrue(courier.getActiveJob().isEmpty());
        assertTrue(courier.isAvailable());
    }

    @Test
    void afterDeliveryTheCourierIsInTheDeliveryDistrict()
    {
        start(courier("C01", "Üsküdar", true));
        int orderId = readyOrderFor("C01");
        login("C01").pickUpOrder(orderId);

        login("C01").deliverOrder(orderId);

        assertEquals("Kadıköy", login("C01").getDistrict());
    }

    @Test
    void goingOnlineTakesTheOldestWaitingOrder()
    {
        start(courier("C01", "Üsküdar", false));
        int acceptedLater = acceptedOrder(LATE);
        int acceptedEarlier = acceptedOrder(EARLY);

        Optional<Order> assigned = login("C01").setOnlineStatus(true);

        assertEquals(acceptedEarlier, orderNumber(assigned.orElseThrow()));
        assertEquals("C01", orders.findById(acceptedEarlier).orElseThrow().getCourierId());
        assertEquals(Optional.of(acceptedEarlier), login("C01").getActiveOrderId());
        assertTrue(orders.findById(acceptedLater).orElseThrow().isWaitingForCourier());
    }

    @Test
    void goingOnlineWithNothingWaitingAssignsNothing()
    {
        start(courier("C01", "Üsküdar", false));

        assertTrue(login("C01").setOnlineStatus(true).isEmpty());
        assertTrue(login("C01").getActiveOrderId().isEmpty());
    }

    @Test
    void deliveringDequeuesTheNextWaitingOrder()
    {
        start(courier("C01", "Üsküdar", true));
        int first = readyOrderFor("C01");
        int third = acceptedOrder(LATE);
        int second = acceptedOrder(EARLY);
        login("C01").pickUpOrder(first);

        Optional<Order> next = login("C01").deliverOrder(first);

        assertEquals(second, orderNumber(next.orElseThrow()));
        assertEquals(Optional.of(second), login("C01").getActiveOrderId());
        assertEquals(List.of(third), orders.findWaitingOrders().stream().map(CourierTest::orderNumber).toList());
    }

    private void start(Courier... startCouriers)
    {
        Restaurant restaurant = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0,
                new ArrayList<>(List.of(new MenuItem("M1", "Lahmacun", "Main", 140.0))));
        TestRestaurantRepository restaurants = new TestRestaurantRepository(restaurant);
        database = TestDatabase.create(tempDir, Map.of(), List.of(startCouriers));
        JsonDistrictRepository districts = new JsonDistrictRepository(
                Map.of(kadikoy.name(), kadikoy, uskudar.name(), uskudar));

        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
        customer = new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street"));
        customers.save(customer);
        orders = new SqliteOrderRepository(database, customers, restaurants);
        couriers = new SqliteCourierRepository(database);

        Customer.setRepositories(customers, restaurants, orders, districts);
        Restaurant.setRepositories(restaurants, orders, couriers, districts);
        Courier.setRepositories(couriers, orders, districts);
    }

    private int acceptedOrder(Clock acceptedAt)
    {
        customer.addItemToCart("R01", "M1", 1, EARLY);
        Order order = customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), EARLY);
        order.accept(15, acceptedAt);
        orders.save(order);
        return orderNumber(order);
    }

    private int readyOrderFor(String courierId)
    {
        int orderId = acceptedOrder(EARLY);
        assertEquals(courierId, Courier.assignBestCourier(orderId, "Kadıköy").orElseThrow().getId());
        Order order = orders.findById(orderId).orElseThrow();
        order.markReady();
        orders.save(order);
        return orderId;
    }

    private Courier login(String courierId)
    {
        return couriers.findById(courierId).orElseThrow();
    }

    private static int orderNumber(Order order)
    {
        return Math.toIntExact(order.getOrderNumber());
    }

    private static Courier courier(String id, String district, boolean online)
    {
        return new Courier(id, "Courier " + id, district, "1234", online, null);
    }

    private void failCourierWrites() throws java.sql.SQLException
    {
        try (var connection = database.openConnection(); var statement = connection.createStatement())
        {
            statement.execute("CREATE TRIGGER fail_update BEFORE UPDATE ON couriers "
                    + "BEGIN SELECT RAISE(ABORT, 'simulated failure'); END");
        }
    }

    @Test
    void failedDeliveryRollsBackBothOrdersAndSession() throws Exception
    {
        start(courier("C01", "Üsküdar", true));
        int job = readyOrderFor("C01");
        int waiting = acceptedOrder(LATE);
        Courier driver = login("C01");
        driver.pickUpOrder(job);
        failCourierWrites();
        assertThrows(IllegalStateException.class, () -> driver.deliverOrder(job));
        assertEquals("Üsküdar", driver.getDistrict());
        assertEquals(Optional.of(job), driver.getActiveOrderId());
        assertEquals(Optional.of(job), login("C01").getActiveOrderId());
        assertEquals(OrderStatus.PICKED_UP, orders.findById(job).orElseThrow().getStatus());
        assertTrue(orders.findById(waiting).orElseThrow().isWaitingForCourier());
    }

    @Test
    void failedOnlineAssignmentLeavesCourierOfflineAndOrderWaiting() throws Exception
    {
        start(courier("C01", "Kadıköy", false));
        int waiting = acceptedOrder(EARLY);
        Courier driver = login("C01");
        failCourierWrites();
        assertThrows(IllegalStateException.class, () -> driver.setOnlineStatus(true));
        assertFalse(driver.isOnline());
        assertFalse(login("C01").isOnline());
        assertTrue(orders.findById(waiting).orElseThrow().isWaitingForCourier());
    }

    @Test
    void failedAssignmentRollsBackRestaurantAcceptance() throws Exception
    {
        start(courier("C01", "Kadıköy", true));
        customer.addItemToCart("R01", "M1", 1, EARLY);
        Order placed = customer.placeOrder(PaymentMethod.CASH_ON_DELIVERY.name(), EARLY);
        int number = orderNumber(placed);
        failCourierWrites();

        assertThrows(IllegalStateException.class, () -> placed.getRestaurant().acceptOrder(number, 20, LATE));

        Order reloaded = orders.findById(number).orElseThrow();
        assertEquals(OrderStatus.PLACED, reloaded.getStatus());
        assertNull(reloaded.getCourierId());
        assertTrue(login("C01").getActiveOrderId().isEmpty());
    }
}
