package edu.marmara.cse3063.foodflow.domain.models;

import java.util.Map;

public record District(String name, Map<String, Double> distances, double sameDistrictKm)
{
    public District
    {
        distances = Map.copyOf(distances);
    }

    double deliveryFeeTo(String targetDistrict)
    {
        if (name.equals(targetDistrict))
        {
            return 15.0 + 7.0 * Math.ceil(sameDistrictKm);
        }
        Double distance = distances.get(targetDistrict);
        if (distance == null)
        {
            throw new IllegalArgumentException("Unknown district: " + targetDistrict);
        }
        return 15.0 + 7.0 * Math.ceil(distance);
    }
}
