package edu.marmara.cse3063.foodflow.domain.models;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;

public class Order
{
    private static final long UNNUMBERED = 0;
    private long orderNumber;
    private long version;
    private OrderStatus status = OrderStatus.CHECKOUT;
    private final PaymentMethod paymentMethod;
    private LocalDateTime placedAt;
    private LocalDateTime acceptedAt;
    private int preparationMinutes;
    private String courierId;
    private final Customer customer;
    private final Restaurant restaurant;
    private final Address deliveryAddress;
    private final ArrayList<OrderLine> lines;
    private final double deliveryFee;
    private final double subtotal;
    private final double total;

    public Order(long orderNumber, Customer customer, Restaurant restaurant, Address deliveryAddress, ArrayList<OrderLine> lines)
    {
        this(orderNumber, customer, restaurant, deliveryAddress, lines,
                PaymentMethod.CASH_ON_DELIVERY, restaurant.getDeliveryFee());
    }

    public Order(long orderNumber, Customer customer, Restaurant restaurant, Address deliveryAddress,
                 ArrayList<OrderLine> lines, PaymentMethod paymentMethod, double deliveryFee,
                 OrderStatus status, LocalDateTime placedAt, LocalDateTime acceptedAt,
                 int preparationMinutes, String courierId)
    {
        this(orderNumber, customer, restaurant, deliveryAddress, lines, paymentMethod, deliveryFee);
        if (status == null || placedAt == null)
        {
            throw new IllegalArgumentException("Status and placed time are required.");
        }
        this.status = status;
        this.placedAt = placedAt;
        this.acceptedAt = acceptedAt;
        this.preparationMinutes = preparationMinutes;
        this.courierId = courierId;
    }

    private Order(long orderNumber, Customer customer, Restaurant restaurant, Address deliveryAddress,
                  ArrayList<OrderLine> lines, PaymentMethod paymentMethod, double deliveryFee)
    {
        this.orderNumber = orderNumber;
        this.paymentMethod = paymentMethod;
        if (customer == null || restaurant == null || deliveryAddress == null || lines == null)
        {
            throw new IllegalArgumentException("Customer, restaurant, delivery address and lines are required.");
        }
        this.customer = customer;
        this.restaurant = restaurant;
        this.deliveryAddress = deliveryAddress;
        this.lines = new ArrayList<>(lines);
        if (this.lines.isEmpty())
        {
            throw new IllegalStateException("An order must contain at least one order line.");
        }

        this.deliveryFee = deliveryFee;
        double subtotal = 0.0;
        for (OrderLine line : this.lines)
        {
            subtotal += line.getLineTotal();
        }
        this.subtotal = subtotal;
        this.total = subtotal + deliveryFee;
    }

    /** A checkout snapshots the cart before confirmation or allocation of a persistent order number. */
    public static Order checkout(Customer customer)
    {
        return checkout(customer, PaymentMethod.CASH_ON_DELIVERY);
    }

    static Order checkout(Customer customer, PaymentMethod paymentMethod)
    {
        Address address = customer.getAddress();
        if (address == null)
        {
            throw new IllegalStateException("A delivery address is required. Please complete the registration.");
        }
        Cart cart = customer.getCart();
        if (cart.isEmpty() || cart.getRestaurant() == null)
        {
            throw new IllegalStateException("The cart must contain at least one menu item.");
        }
        ArrayList<OrderLine> lines = new ArrayList<>();
        for (CartLine line : cart.getLines())
        {
            MenuItem item = line.getMenuItem();
            lines.add(new OrderLine(item.getName(), item.getPrice(), line.getQuantity()));
        }
        Restaurant restaurant = cart.getRestaurant();
        return new Order(UNNUMBERED, customer, restaurant, address, lines, paymentMethod,
                customer.deliveryFeeFor(restaurant, address));
    }

    void place(LocalDateTime placedAt)
    {
        if (orderNumber != UNNUMBERED || status != OrderStatus.CHECKOUT)
        {
            throw new IllegalStateException("Only a checkout can be placed.");
        }
        this.placedAt = placedAt;
        status = OrderStatus.PLACED;
    }

    public void cancel()
    {
        if (status != OrderStatus.PLACED)
        {
            throw new IllegalStateException("Only a PLACED order can be cancelled.");
        }
        status = OrderStatus.CANCELLED;
    }

    public void accept(int preparationMinutes, Clock clock)
    {
        if (status != OrderStatus.PLACED) throw new IllegalStateException("Only a PLACED order can be accepted.");
        if (preparationMinutes < 5 || preparationMinutes > 90)
        {
            throw new IllegalArgumentException("Preparation time must be between 5 and 90 minutes.");
        }
        acceptedAt = LocalDateTime.now(clock);
        this.preparationMinutes = preparationMinutes;
        status = OrderStatus.ACCEPTED;
    }

    public void markReady()
    {
        if (status != OrderStatus.ACCEPTED) throw new IllegalStateException("Only an ACCEPTED order can be marked ready.");
        status = OrderStatus.READY;
    }

    public void markPickedUp(String courierId)
    {
        if (this.courierId == null || !this.courierId.equals(courierId))
        {
            throw new IllegalStateException("Only the assigned courier can pick up this order.");
        }
        if (status != OrderStatus.READY) throw new IllegalStateException("Only a READY order can be picked up.");
        status = OrderStatus.PICKED_UP;
    }

    public void markDelivered()
    {
        if (status != OrderStatus.PICKED_UP) throw new IllegalStateException("Only a PICKED_UP order can be delivered.");
        status = OrderStatus.DELIVERED;
    }

    public void assignCourier(String courierId)
    {
        if (!isWaitingForCourier()) throw new IllegalStateException("This order is not waiting for a courier.");
        if (courierId == null || courierId.isBlank()) throw new IllegalArgumentException("Courier ID is required.");
        this.courierId = courierId;
    }

    public boolean isWaitingForCourier()
    {
        return (status == OrderStatus.ACCEPTED || status == OrderStatus.READY) && courierId == null;
    }

    public LocalDateTime getAcceptedAt()
    {
        return acceptedAt;
    }

    public int getPreparationMinutes()
    {
        return preparationMinutes;
    }

    public String getCourierId()
    {
        return courierId;
    }

    public Order copy()
    {
        Order copy = new Order(orderNumber, customer, restaurant, deliveryAddress, lines, paymentMethod, deliveryFee);
        copy.placedAt = placedAt;
        copy.status = status;
        copy.acceptedAt = acceptedAt;
        copy.preparationMinutes = preparationMinutes;
        copy.courierId = courierId;
        copy.version = version;
        return copy;
    }

    public long getVersion()
    {
        return version;
    }

    public void recordSave(int number)
    {
        if (number < 1 || (orderNumber != UNNUMBERED && orderNumber != number))
        {
            throw new IllegalArgumentException("Invalid order number.");
        }
        orderNumber = number;
        version++;
    }

    public LocalDateTime getPlacedAt()
    {
        return placedAt;
    }

    public long getOrderNumber()
    {
        return orderNumber;
    }

    public OrderStatus getStatus()
    {
        return status;
    }

    public void setStatus(OrderStatus status)
    {
        if (status == OrderStatus.ACCEPTED)
        {
            throw new IllegalArgumentException("Use accept to supply the preparation time and clock.");
        }
        if (status == OrderStatus.READY)
        {
            markReady();
            return;
        }
        if (status == null)
        {
            throw new IllegalArgumentException("Status cannot be null.");
        }
        this.status = status;
    }

    public PaymentMethod getPaymentMethod()
    {
        return paymentMethod;
    }

    public Customer getCustomer()
    {
        return customer;
    }

    public Restaurant getRestaurant()
    {
        return restaurant;
    }

    public Address getDeliveryAddress()
    {
        return deliveryAddress;
    }

    public ArrayList<OrderLine> getLines()
    {
        return new ArrayList<>(lines);
    }

    public double getDeliveryFee()
    {
        return deliveryFee;
    }

    public double getSubtotal()
    {
        return subtotal;
    }

    public double getTotal()
    {
        return total;
    }
}
