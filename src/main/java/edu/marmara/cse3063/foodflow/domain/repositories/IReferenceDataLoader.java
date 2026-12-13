package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.District;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.util.List;
import java.util.Map;

/** Loads the reference data (restaurants, districts, couriers) at startup. */
public interface IReferenceDataLoader
{
    /** Loads the restaurants by ID. */
    Map<String, Restaurant> loadRestaurants();

    /** Loads the districts by name. */
    Map<String, District> loadDistricts();

    /** Loads the couriers. */
    List<Courier> loadCouriers();
}
