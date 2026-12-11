package edu.marmara.cse3063.foodflow.infrastructure.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.OrderStatus;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

public class InMemoryOrderRepository implements IOrderRepository
{
    private final NavigableMap<Integer, Order> store = new TreeMap<>();

    @Override
    public void save(Order order)
    {
        int number = Math.toIntExact(order.getOrderNumber());
        if (number == 0)
        {
            if (order.getStatus() != OrderStatus.PLACED) throw new IllegalStateException("Only a placed order can be saved as new.");
            number = store.isEmpty() ? 1 : Math.incrementExact(store.lastKey());
        }
        else
        {
            Order current = store.get(number);
            if (current == null || current.getVersion() != order.getVersion())
            {
                throw new IllegalStateException("Unknown or outdated order " + number + ".");
            }
        }
        order.recordSave(number);
        store.put(number, order.copy());
    }

    @Override
    public Optional<Order> findById(int orderId)
    {
        return Optional.ofNullable(store.get(orderId)).map(Order::copy);
    }

    @Override
    public List<Order> findByRestaurantId(String restaurantId)
    {
        String id = restaurantId.strip();
        List<Order> result = new ArrayList<>();
        for (Order order : store.values())
        {
            Restaurant restaurant = order.getRestaurant();
            if (restaurant.getId().equals(id))
            {
                result.add(order.copy());
            }
        }
        return result;
    }

    @Override
    public List<Order> findByCustomerEmail(String email)
    {
        Objects.requireNonNull(email, "email");
        String key = email.trim();
        List<Order> result = new ArrayList<>();
        for (Order order : store.values())
        {
            Customer customer = order.getCustomer();
            if (customer.getEmail().equalsIgnoreCase(key))
            {
                result.add(order.copy());
            }
        }
        return result;
    }

    @Override
    public List<Order> findWaitingOrders()
    {
        // The store is ordered by order number, so the list starts in that order.
        // Sorting by accepted time keeps that order for equal times (List.sort is stable).
        List<Order> result = new ArrayList<>();
        for (Order order : store.values())
        {
            if (order.isWaitingForCourier())
            {
                result.add(order.copy());
            }
        }
        result.sort(Comparator.comparing(Order::getAcceptedAt));
        return result;
    }
}
