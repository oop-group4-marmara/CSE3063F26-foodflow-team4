package edu.marmara.cse3063.foodflow.domain.models;

import java.util.Map;

/**
 * A district and its distances to other districts.
 *
 * <p>GRASP Information Expert: knows the distances (BR-12).
 * SRP: only distance and delivery fee rules.
 */
public record District(String name, Map<String, Double> distances, double sameDistrictKm)
{
    /** Copies the distances map. */
    public District
    {
        distances = Map.copyOf(distances);
    }

    /** Returns the distance in km to the target district. */
    public double getDistanceTo(String targetDistrict)
    {
        if (name.equals(targetDistrict))
        {
            return sameDistrictKm;
        }
        Double distance = distances.get(targetDistrict);
        if (distance == null)
        {
            throw new IllegalArgumentException("Unknown district: " + targetDistrict);
        }
        return distance;
    }

    /** Returns 15 TL + 7 TL per started km (BR-12). */
    public double calculateDeliveryFeeTo(String targetDistrict)
    {
        return 15.0 + 7.0 * Math.ceil(getDistanceTo(targetDistrict));
    }
}
