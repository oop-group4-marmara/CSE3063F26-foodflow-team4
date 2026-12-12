package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.District;
import edu.marmara.cse3063.foodflow.domain.repositories.IDistrictRepository;

import java.util.Map;
import java.util.Optional;

/**
 * Provides lookups over an in-memory catalog of districts loaded from JSON.
 *
 * <p>GRASP Protected Variations applies here because callers use
 * {@link IDistrictRepository} independently of the catalog's file format.
 */
public class JsonDistrictRepository implements IDistrictRepository {
    private final Map<String, District> districts;

    /** Creates a repository with an empty district catalog. */
    public JsonDistrictRepository() {
        this(Map.of());
    }

    /**
     * Creates a repository from an immutable copy of a district catalog.
     *
     * @param districts the districts keyed by name
     */
    public JsonDistrictRepository(Map<String, District> districts) {
        this.districts = Map.copyOf(districts);
    }

    /**
     * Looks up a district by its exact name.
     *
     * @param name the district name
     * @return the matching district, or an empty result if the name is null or unknown
     */
    @Override
    public Optional<District> findByName(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(districts.get(name));
    }

    /**
     * Returns the complete district catalog.
     *
     * @return the immutable map keyed by district name
     */
    @Override
    public Map<String, District> findAllAsMap() {
        return districts;
    }
}
