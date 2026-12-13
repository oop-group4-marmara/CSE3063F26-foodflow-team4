package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.ICourierRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IDistrictRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;

/**
 * A courier with a current district, an online state and at most one active order.
 *
 * <p>As a GRASP Information Expert, the courier knows whether it is online and which order it
 * holds, so it decides whether it can go offline, be assigned, pick up or deliver.
 */
public class Courier {
    private static final Comparator<Order> OLDEST_WAITING_FIRST = Comparator
            .comparing(Order::getAcceptedAt, Comparator.nullsLast(Comparator.<LocalDateTime>naturalOrder()))
            .thenComparingLong(Order::getOrderNumber);

    private static ICourierRepository repository;
    private static IOrderRepository orderRepository;
    private static IDistrictRepository districtRepository;

    private final String id;
    private final String name;
    private final String pin;
    private String district;
    private boolean online;
    private Integer activeOrderId;

    /** Creates a courier with its current state. */
    public Courier(String id, String name, String district, String pin, boolean online, Integer activeOrderId) {
        this.id = id;
        this.name = name;
        this.district = district;
        this.pin = pin;
        this.online = online;
        this.activeOrderId = activeOrderId;
    }

    /** Connects only the courier repository. */
    public static void setRepository(ICourierRepository couriers) {
        if (couriers == null) {
            throw new IllegalArgumentException("Courier repository cannot be null.");
        }
        repository = couriers;
    }

    /** Connects the repositories the courier needs. */
    public static void setRepositories(ICourierRepository couriers, IOrderRepository orders,
                                       IDistrictRepository districts) {
        if (couriers == null || orders == null || districts == null) {
            throw new IllegalArgumentException("Repositories cannot be null.");
        }
        repository = couriers;
        orderRepository = orders;
        districtRepository = districts;
    }

    /** Logs a courier in. Returns empty if the ID or PIN is wrong. */
    public static Optional<Courier> authenticate(String courierId, String pin) {
        if (courierId == null || courierId.isBlank() || pin == null) {
            return Optional.empty();
        }
        return repository.findById(courierId.strip())
                .filter(courier -> pin.equals(courier.getPin()));
    }

    /** Assigns the nearest available courier to the order (BR-15), or returns empty. */
    public static Optional<Courier> assignBestCourier(int orderId, String restaurantDistrict) {
        Optional<Order> foundOrder = orderRepository.findById(orderId);
        if (foundOrder.isEmpty()) {
            throw new IllegalArgumentException("Order not found.");
        }
        return assignBestCourier(foundOrder.get(), restaurantDistrict);
    }

    static Optional<Courier> assignBestCourier(Order order, String restaurantDistrict) {
        Optional<District> foundDistrict = districtRepository.findByName(restaurantDistrict);
        if (foundDistrict.isEmpty()) {
            throw new IllegalArgumentException("Unknown district: " + restaurantDistrict);
        }
        District district = foundDistrict.get();

        Courier best = null;
        double bestDistance = 0.0;
        for (Courier courier : repository.findAll()) {
            if (!courier.isAvailable()) {
                continue;
            }
            double distance = district.getDistanceTo(courier.getDistrict());
            if (best == null || distance < bestDistance
                    || (distance == bestDistance && courier.getId().compareTo(best.getId()) < 0)) {
                best = courier;
                bestDistance = distance;
            }
        }
        if (best == null) {
            orderRepository.save(order);
            return Optional.empty();
        }

        best.getAssignedTo(order);
        orderRepository.saveDispatch(best, List.of(order));
        return Optional.of(best);
    }

    /**
     * Sets the courier online or offline. A courier who comes online without an active order is
     * assigned the oldest waiting order.
     *
     * @param online the requested status
     * @return the order assigned when the courier came online, or an empty result
     * @throws IllegalStateException if the courier goes offline with an active order
     */
    public Optional<Order> setOnlineStatus(boolean online) {
        if (!online && hasActiveJob()) {
            throw new IllegalStateException("Finish the active order before going offline.");
        }
        boolean cameOnline = online && !this.online;
        Courier updated = new Courier(id, name, district, pin, online, activeOrderId);
        Optional<Order> assigned = cameOnline ? updated.takeOldestWaitingOrder() : Optional.empty();
        if (assigned.isPresent()) {
            orderRepository.saveDispatch(updated, List.of(assigned.get()));
        } else {
            repository.save(updated);
        }
        this.online = online;
        activeOrderId = updated.activeOrderId;
        return assigned;
    }

    /**
     * Picks up the courier's active order.
     *
     * @param orderId the order number
     * @throws IllegalStateException if the order is not this courier's active order or is not READY
     */
    public void pickUpOrder(int orderId) {
        Order order = loadOwnJob(orderId, "pick up");
        order.markPickedUp(id);
        orderRepository.save(order);
    }

    /**
     * Delivers the courier's active order, moves the courier to the delivery district and assigns
     * the oldest waiting order.
     *
     * @param orderId the order number
     * @return the next assigned order, or an empty result
     * @throws IllegalStateException if the order is not this courier's active order or is not PICKED_UP
     */
    public Optional<Order> deliverOrder(int orderId) {
        Order order = loadOwnJob(orderId, "deliver");
        order.markDelivered();
        // Publish the new location and job to the session only after commit.
        Courier updated = new Courier(id, name, order.getDeliveryAddress().district(), pin, online, null);
        Optional<Order> next = updated.takeOldestWaitingOrder();
        List<Order> changes = new ArrayList<>();
        changes.add(order);
        next.ifPresent(changes::add);
        orderRepository.saveDispatch(updated, changes);
        district = updated.district;
        activeOrderId = updated.activeOrderId;
        return next;
    }

    /**
     * Assigns the order to this courier without saving either of them.
     *
     * @param order an order waiting for a courier
     * @throws IllegalStateException if the courier is offline or already has an active order
     */
    public void getAssignedTo(Order order) {
        if (order == null) {
            throw new IllegalArgumentException("Order cannot be null.");
        }
        if (!online) {
            throw new IllegalStateException("An offline courier cannot be assigned an order.");
        }
        if (hasActiveJob()) {
            throw new IllegalStateException("Courier " + id + " already has an active order.");
        }
        order.assignCourier(id);
        activeOrderId = Math.toIntExact(order.getOrderNumber());
    }

    /**
     * Looks up the courier's active order.
     *
     * @return the active order, or an empty result if the courier has none
     */
    public Optional<Order> getActiveJob() {
        if (activeOrderId == null) {
            return Optional.empty();
        }
        return orderRepository.findById(activeOrderId);
    }

    private Optional<Order> takeOldestWaitingOrder() {
        if (!isAvailable()) {
            return Optional.empty();
        }
        Optional<Order> oldest = orderRepository.findWaitingOrders().stream()
                .filter(Order::isWaitingForCourier)
                .min(OLDEST_WAITING_FIRST);
        oldest.ifPresent(this::getAssignedTo);
        return oldest;
    }

    private Order loadOwnJob(int orderId, String action) {
        if (activeOrderId == null) {
            throw new IllegalStateException("No active order to " + action + ".");
        }
        if (activeOrderId != orderId) {
            throw new IllegalStateException("Only the assigned courier can " + action + " order " + orderId + ".");
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalStateException("The active order could not be found."));
        if (!id.equals(order.getCourierId())) {
            throw new IllegalStateException("Only the assigned courier can " + action + " order " + orderId + ".");
        }
        return order;
    }

    private boolean hasActiveJob() {
        return activeOrderId != null;
    }

    /** Returns true if the courier is online and has no active order. */
    public boolean isAvailable() {
        return online && !hasActiveJob();
    }

    /** Returns the courier ID. */
    public String getId() {
        return id;
    }

    /** Returns the courier name. */
    public String getName() {
        return name;
    }

    /** Returns the district the courier is in now. */
    public String getDistrict() {
        return district;
    }

    /** Returns the courier PIN. */
    public String getPin() {
        return pin;
    }

    /** Returns true if the courier is online. */
    public boolean isOnline() {
        return online;
    }

    /** Returns the active order ID, or empty if there is none. */
    public Optional<Integer> getActiveOrderId() {
        return Optional.ofNullable(activeOrderId);
    }
}
