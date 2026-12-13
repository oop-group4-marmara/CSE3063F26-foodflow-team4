package edu.marmara.cse3063.foodflow.domain.models;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;

/**
 * An order of a customer from one restaurant.
 *
 * <p>GRASP Information Expert: knows its status, so it guards the transitions
 * (BR-13, BR-14); knows its lines and fee, so it computes subtotal and total.
 * GRASP Creator: contains and creates OrderLine.
 */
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
    private String rejectionReason;
    private final Customer customer;
    private final Restaurant restaurant;
    private final Address deliveryAddress;
    private final ArrayList<OrderLine> lines;
    private final double deliveryFee;
    private final double subtotal;
    private final double total;

    /** Creates a checkout order with cash on delivery. */
    public Order(long orderNumber, Customer customer, Restaurant restaurant, Address deliveryAddress, ArrayList<OrderLine> lines)
    {
        this(orderNumber, customer, restaurant, deliveryAddress, lines,
                PaymentMethod.CASH_ON_DELIVERY, restaurant.getDeliveryFee());
    }

    /** Rebuilds a saved order without a rejection reason. */
    public Order(long orderNumber, Customer customer, Restaurant restaurant, Address deliveryAddress,
                 ArrayList<OrderLine> lines, PaymentMethod paymentMethod, double deliveryFee,
                 OrderStatus status, LocalDateTime placedAt, LocalDateTime acceptedAt,
                 int preparationMinutes, String courierId)
    {
        this(orderNumber, customer, restaurant, deliveryAddress, lines, paymentMethod, deliveryFee,
            status, placedAt, acceptedAt, preparationMinutes, courierId, null);
    }

    /** Rebuilds a saved order with all its fields. */
    public Order(long orderNumber, Customer customer, Restaurant restaurant, Address deliveryAddress,
                 ArrayList<OrderLine> lines, PaymentMethod paymentMethod, double deliveryFee,
                 OrderStatus status, LocalDateTime placedAt, LocalDateTime acceptedAt,
                 int preparationMinutes, String courierId, String rejectionReason)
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
        this.rejectionReason = rejectionReason;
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
        Cart cart = customer.refreshCart();
        if (cart.isEmpty() || cart.getRestaurant() == null)
        {
            throw new IllegalStateException("The cart must contain at least one menu item.");
        }
        ArrayList<OrderLine> lines = new ArrayList<>();
        for (CartLine line : cart.getLines())
        {
            MenuItem item = line.getMenuItem();
            if (!item.isAvailable())
            {
                throw new IllegalStateException("Remove unavailable item " + item.getId() + " from the cart first.");
            }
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

    /** Cancels a PLACED order. */
    public void cancel()
    {
        if (status != OrderStatus.PLACED)
        {
            throw new IllegalStateException("Only a PLACED order can be cancelled.");
        }
        status = OrderStatus.CANCELLED;
    }

    /**
     * Accepts the order and records the preparation time and acceptance timestamp.
     *
     * @param preparationMinutes the estimated preparation time, from 5 to 90 minutes
     * @param clock the clock used to determine the acceptance timestamp
     * @throws IllegalStateException if this order is not in the PLACED state
     * @throws IllegalArgumentException if the preparation time is outside 5–90 minutes
     *         or the clock is null
     */
    public void accept(int preparationMinutes, Clock clock)
    {
        if (status != OrderStatus.PLACED)
        {
            throw new IllegalStateException("Only a PLACED order can be accepted.");
        }

        if (preparationMinutes < 5 || preparationMinutes > 90)
        {
            throw new IllegalArgumentException("Preparation time must be between 5 and 90 minutes.");
        }

        if (clock == null)
        {
            throw new IllegalArgumentException("Clock cannot be null.");
        }

        acceptedAt = LocalDateTime.now(clock);
        this.preparationMinutes = preparationMinutes;
        status = OrderStatus.ACCEPTED;
    }

    /**
     * Rejects the order and records the reason
     *
     * @param reason the reason for rejection
     * @throws IllegalStateException if this order is not in the PLACED state
     * @throws IllegalArgumentException if the reason is null or blank
     */
    public void reject(String reason) {
        if (status != OrderStatus.PLACED) {
            throw new IllegalStateException("Only PLACED orders can be rejected.");
        }

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason is required.");
        }

        rejectionReason = reason.strip();
        status = OrderStatus.REJECTED;
    }

    /** Marks an ACCEPTED order as READY. */
    public void markReady()
    {
        if (status != OrderStatus.ACCEPTED) throw new IllegalStateException("Only an ACCEPTED order can be marked ready.");
        status = OrderStatus.READY;
    }

    /** Marks a READY order as PICKED_UP by its assigned courier. */
    public void markPickedUp(String courierId)
    {
        if (this.courierId == null || !this.courierId.equals(courierId))
        {
            throw new IllegalStateException("Only the assigned courier can pick up this order.");
        }
        if (status != OrderStatus.READY) throw new IllegalStateException("Only a READY order can be picked up.");
        status = OrderStatus.PICKED_UP;
    }

    /** Marks a PICKED_UP order as DELIVERED. */
    public void markDelivered()
    {
        if (status != OrderStatus.PICKED_UP) throw new IllegalStateException("Only a PICKED_UP order can be delivered.");
        status = OrderStatus.DELIVERED;
    }

    /** Assigns a courier to an order that is waiting for one. */
    public void assignCourier(String courierId)
    {
        if (!isWaitingForCourier()) throw new IllegalStateException("This order is not waiting for a courier.");
        if (courierId == null || courierId.isBlank()) throw new IllegalArgumentException("Courier ID is required.");
        this.courierId = courierId;
    }

    /** Returns true if the order is ACCEPTED or READY and has no courier. */
    public boolean isWaitingForCourier()
    {
        return (status == OrderStatus.ACCEPTED || status == OrderStatus.READY) && courierId == null;
    }

    /** Returns when the order was accepted. */
    public LocalDateTime getAcceptedAt()
    {
        return acceptedAt;
    }

    /** Returns the preparation time in minutes. */
    public int getPreparationMinutes()
    {
        return preparationMinutes;
    }

    /** Returns the assigned courier ID, or null. */
    public String getCourierId()
    {
        return courierId;
    }

    /** Returns a copy of this order. */
    public Order copy()
    {
        Order copy = new Order(orderNumber, customer, restaurant, deliveryAddress, lines, paymentMethod, deliveryFee);
        copy.placedAt = placedAt;
        copy.status = status;
        copy.acceptedAt = acceptedAt;
        copy.preparationMinutes = preparationMinutes;
        copy.courierId = courierId;
        copy.rejectionReason = rejectionReason;
        copy.version = version;
        return copy;
    }

    /** Returns how many times the order was saved. */
    public long getVersion()
    {
        return version;
    }

    /** Sets the order number given by the repository and increases the version. */
    public void recordSave(int number)
    {
        if (number < 1 || (orderNumber != UNNUMBERED && orderNumber != number))
        {
            throw new IllegalArgumentException("Invalid order number.");
        }
        orderNumber = number;
        version++;
    }

    /** Returns when the order was placed. */
    public LocalDateTime getPlacedAt()
    {
        return placedAt;
    }

    /** Returns the order number. */
    public long getOrderNumber()
    {
        return orderNumber;
    }

    /** Returns the order status. */
    public OrderStatus getStatus()
    {
        return status;
    }

    /** Returns the rejection reason, or null. */
    public String getRejectionReason()
    {
        return rejectionReason;
    }

    /** Returns the payment method. */
    public PaymentMethod getPaymentMethod()
    {
        return paymentMethod;
    }

    /** Returns the customer of the order. */
    public Customer getCustomer()
    {
        return customer;
    }

    /** Returns the restaurant of the order. */
    public Restaurant getRestaurant()
    {
        return restaurant;
    }

    /** Returns the delivery address. */
    public Address getDeliveryAddress()
    {
        return deliveryAddress;
    }

    /** Returns the order lines. */
    public ArrayList<OrderLine> getLines()
    {
        return new ArrayList<>(lines);
    }

    /** Returns the delivery fee. */
    public double getDeliveryFee()
    {
        return deliveryFee;
    }

    /** Returns the sum of the line totals. */
    public double getSubtotal()
    {
        return subtotal;
    }

    /** Returns subtotal plus delivery fee. */
    public double getTotal()
    {
        return total;
    }
}