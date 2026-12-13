package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.District;

import java.util.Map;
import java.util.Optional;

/** Finds districts (DIP: the domain owns it, the DAL implements it). */
public interface IDistrictRepository
{
    /** Finds a district by name. */
    Optional<District> findByName(String name);
    /** Returns all districts by name. */
    Map<String, District> findAllAsMap();
}
