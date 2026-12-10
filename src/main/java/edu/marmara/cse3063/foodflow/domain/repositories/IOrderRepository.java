package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Order;

import java.util.List;
import java.util.Optional;

public interface IOrderRepository
{
    Optional<Order> findById(int orderId);

    List<Order> findByRestaurantId(String restaurantId);

    /** Returns the customer's orders in ascending order number. */
    List<Order> findByCustomerEmail(String email);

    /** Returns unassigned accepted or ready orders, earliest acceptance first. */
    List<Order> findWaitingOrders();

    /** Assigns a number on first save and updates the same order on later saves. */
    void save(Order order);
}
