package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.District;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;

import java.util.List;
import java.util.Map;

public interface IReferenceDataLoader
{
    Map<String, Restaurant> loadRestaurants();

    Map<String, District> loadDistricts();

    List<Courier> loadCouriers();
}
