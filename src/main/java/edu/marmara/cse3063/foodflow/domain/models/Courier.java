package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.ICourierRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IDistrictRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;

import java.util.Optional;

public class Courier {
    private static ICourierRepository repository;
    private static IOrderRepository orderRepository;
    private static IDistrictRepository districtRepository;

    private final String id;
    private final String name;
    private final String district;
    private final String pin;
    private final boolean online;
    private final Optional<Integer> activeOrderId;

    public Courier(String id, String name, String district, String pin, boolean online, Integer activeOrderId) {
        this.id = id;
        this.name = name;
        this.district = district;
        this.pin = pin;
        this.online = online;
        this.activeOrderId = Optional.ofNullable(activeOrderId);
    }

    public static void setRepository(ICourierRepository couriers) {
        if (couriers == null) {
            throw new IllegalArgumentException("Courier repository cannot be null.");
        }
        repository = couriers;
    }

    public static void setRepositories(ICourierRepository couriers, IOrderRepository orders,
                                       IDistrictRepository districts) {
        if (couriers == null || orders == null || districts == null) {
            throw new IllegalArgumentException("Repositories cannot be null.");
        }
        repository = couriers;
        orderRepository = orders;
        districtRepository = districts;
    }

    public static Optional<Courier> assignBestCourier(int orderId, String restaurantDistrict) {
        Optional<Order> foundOrder = orderRepository.findById(orderId);
        if (foundOrder.isEmpty()) {
            throw new IllegalArgumentException("Order not found.");
        }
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
            return Optional.empty();
        }

        Order order = foundOrder.get();
        order.assignCourier(best.getId());
        orderRepository.save(order);
        Courier assigned = new Courier(best.id, best.name, best.district, best.pin, true, orderId);
        repository.save(assigned);
        return Optional.of(assigned);
    }

    public boolean isAvailable() {
        return online && activeOrderId.isEmpty();
    }

    public static Optional<Courier> authenticate(String courierId, String pin) {
        if (courierId == null || courierId.isBlank() || pin == null) {
            return Optional.empty();
        }
        return repository.findById(courierId.strip())
                .filter(courier -> pin.equals(courier.getPin()));
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDistrict() {
        return district;
    }

    public String getPin() {
        return pin;
    }

    public boolean isOnline() {
        return online;
    }

    public Optional<Integer> getActiveOrderId() {
        return activeOrderId;
    }
}
