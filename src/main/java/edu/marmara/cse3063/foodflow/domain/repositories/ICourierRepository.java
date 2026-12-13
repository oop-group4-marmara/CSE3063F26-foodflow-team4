package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Courier;

import java.util.List;
import java.util.Optional;

/** Stores and finds couriers (DIP: the domain owns it, the DAL implements it). */
public interface ICourierRepository {
    /** Finds a courier by ID. */
    Optional<Courier> findById(String id);
    /** Returns all couriers. */
    List<Courier> findAll();
    /** Saves the courier's state. */
    void save(Courier courier);
}
