package edu.marmara.cse3063.foodflow.domain.models;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OrderStateMachineTest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T10:30:00Z"), ZoneOffset.UTC);
    private Order order;

    @BeforeEach
    void setUp()
    {
        Customer customer = new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda"));
        Restaurant restaurant = new Restaurant("R01", "Kebapçı", "Turkish", null, "Kadıköy", 25.0);
        ArrayList<OrderLine> lines = new ArrayList<>(List.of(new OrderLine("Kebap", 180.0, 1)));
        order = new Order(0, customer, restaurant, customer.getAddress(), lines);
    }

    @Test
    void allowedTransitionsReachDelivered()
    {
        assertEquals(OrderStatus.CHECKOUT, order.getStatus());

        order.place(LocalDateTime.now(CLOCK));
        assertEquals(OrderStatus.PLACED, order.getStatus());

        order.accept(25, CLOCK);
        assertEquals(OrderStatus.ACCEPTED, order.getStatus());
        assertEquals(25, order.getPreparationMinutes());
        assertEquals(LocalDateTime.now(CLOCK), order.getAcceptedAt());

        order.assignCourier("C01");
        assertEquals("C01", order.getCourierId());

        order.markReady();
        assertEquals(OrderStatus.READY, order.getStatus());

        order.markPickedUp("C01");
        assertEquals(OrderStatus.PICKED_UP, order.getStatus());

        order.markDelivered();
        assertEquals(OrderStatus.DELIVERED, order.getStatus());
    }

    @Test
    void rejectedTransitionsAndNullClockAreRefused()
    {
        assertThrows(IllegalStateException.class, () -> order.accept(20, CLOCK));
        assertThrows(IllegalStateException.class, () -> order.reject("Closed"));
        assertThrows(IllegalStateException.class, () -> order.cancel());

        order.place(LocalDateTime.now(CLOCK));
        assertThrows(IllegalArgumentException.class, () -> order.accept(20, null));
        assertThrows(IllegalArgumentException.class, () -> order.accept(4, CLOCK));
        assertThrows(IllegalStateException.class, () -> order.markReady());

        order.accept(20, CLOCK);
        assertThrows(IllegalStateException.class, () -> order.cancel());
        assertThrows(IllegalStateException.class, () -> order.reject("Too busy"));
        assertThrows(IllegalStateException.class, () -> order.markPickedUp("C01"));

        order.assignCourier("C01");
        order.markReady();
        assertThrows(IllegalStateException.class, () -> order.markPickedUp("C02"));
        assertThrows(IllegalStateException.class, () -> order.markDelivered());
    }

    @Test
    void finalStatesRejectFurtherTransitions()
    {
        order.place(LocalDateTime.now(CLOCK));
        order.reject("  Out of stock  ");
        assertEquals(OrderStatus.REJECTED, order.getStatus());
        assertEquals("Out of stock", order.getRejectionReason());

        assertThrows(IllegalStateException.class, () -> order.accept(15, CLOCK));
        assertThrows(IllegalStateException.class, () -> order.cancel());
        assertThrows(IllegalStateException.class, () -> order.markReady());
        assertThrows(IllegalStateException.class, () -> order.assignCourier("C01"));
    }
}