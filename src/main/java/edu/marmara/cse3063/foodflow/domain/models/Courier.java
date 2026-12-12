package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.ICourierRepository;

import java.util.Objects;
import java.util.Optional;

public class Courier {
    private static ICourierRepository repository;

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
        repository = Objects.requireNonNull(couriers, "couriers");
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
