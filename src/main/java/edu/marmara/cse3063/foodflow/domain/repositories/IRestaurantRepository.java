package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.util.List;
import java.util.Optional;

/** Stores and finds restaurants (DIP: the domain owns it, the DAL implements it). */
public interface IRestaurantRepository
{
    /** Returns all restaurants. */
    List<Restaurant> findAll();
    /** Finds a restaurant by ID. */
    Optional<Restaurant> findById(String id);
    /** Saves the restaurant's menu changes. */
    void save(Restaurant restaurant);
}
