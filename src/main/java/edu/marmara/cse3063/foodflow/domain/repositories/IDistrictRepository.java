package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.District;

import java.util.Optional;

public interface IDistrictRepository
{
    Optional<District> findByName(String name);
}
