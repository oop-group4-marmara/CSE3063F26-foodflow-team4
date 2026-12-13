package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.Courier;

import java.util.List;
import java.util.Optional;

/**
 * Stores and finds orders.
 *
 * <p>Protected Variations / DIP (applies to all five repository interfaces): the domain owns the
 * interfaces, the DAL implements them.
 */
public interface IOrderRepository
{
    /** Finds an order by its number. */
    Optional<Order> findById(int orderId);

    /** Returns the orders of a restaurant. */
    List<Order> findByRestaurantId(String restaurantId);

    /** Returns the customer's orders in ascending order number. */
    List<Order> findByCustomerEmail(String email);

    /** Returns unassigned accepted or ready orders, earliest acceptance first. */
    List<Order> findWaitingOrders();

    /** Assigns a number on first save and updates the same order on later saves. */
    void save(Order order);

    /** Commits a courier and affected existing orders together, in the supplied order. */
    void saveDispatch(Courier courier, List<Order> changes);
}
