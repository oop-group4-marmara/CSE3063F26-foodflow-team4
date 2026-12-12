package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public class TestRestaurantRepository implements IRestaurantRepository
{
    private final Map<String, Restaurant> restaurants = new LinkedHashMap<>();

    public TestRestaurantRepository(Restaurant... restaurants)
    {
        for (Restaurant restaurant : restaurants)
        {
            this.restaurants.put(restaurant.getId(), restaurant);
        }
    }

    @Override
    public ArrayList<Restaurant> findAll()
    {
        return new ArrayList<>(restaurants.values());
    }

    @Override
    public Optional<Restaurant> findById(String id)
    {
        return Optional.ofNullable(restaurants.get(id));
    }
    @Override
    public void save(Restaurant restaurant)
    {
        if (restaurants.replace(restaurant.getId(), restaurant) == null)
        {
            throw new IllegalArgumentException("Unknown restaurant ID: " + restaurant.getId());
        }
    }
}
