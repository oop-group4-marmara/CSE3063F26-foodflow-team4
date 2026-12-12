package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.util.List;
import java.util.Optional;

public interface IRestaurantRepository
{
    List<Restaurant> findAll();
    Optional<Restaurant> findById(String id);
    void save(Restaurant restaurant);
}
