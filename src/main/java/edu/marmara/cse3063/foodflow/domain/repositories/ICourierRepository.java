package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Courier;

import java.util.List;
import java.util.Optional;

public interface ICourierRepository {
    Optional<Courier> findById(String id);
    List<Courier> findAll();
    void save(Courier courier);
}
