package edu.marmara.cse3063.foodflow.infrastructure.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Order;
import edu.marmara.cse3063.foodflow.domain.models.OrderStatus;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;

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
    public synchronized void save(Order order)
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
    public synchronized Optional<Order> findById(int orderId)
    {
        return Optional.ofNullable(store.get(orderId)).map(Order::copy);
    }

    @Override
    public synchronized List<Order> findByRestaurantId(String restaurantId)
    {
        String id = restaurantId.strip();
        return store.values().stream()
                .filter(order -> order.getRestaurant().getId().equals(id))
                .map(Order::copy).toList();
    }

    @Override
    public synchronized List<Order> findByCustomerEmail(String email)
    {
        Objects.requireNonNull(email, "email");
        String key = email.trim();
        return store.values().stream()
                .filter(order -> order.getCustomer().getEmail().equalsIgnoreCase(key))
                .map(Order::copy).toList();
    }

    @Override
    public synchronized List<Order> findWaitingOrders()
    {
        return store.values().stream()
                .filter(Order::isWaitingForCourier)
                .sorted(Comparator.comparing(Order::getAcceptedAt).thenComparingLong(Order::getOrderNumber))
                .map(Order::copy).toList();
    }
}
