package edu.marmara.cse3063.foodflow.domain.models;

import java.util.Map;
import java.util.OptionalDouble;

public record District(String name, Map<String, Double> distances, double sameDistrictKm)
{
    public District
    {
        distances = Map.copyOf(distances);
    }

    OptionalDouble deliveryFeeTo(String targetDistrict)
    {
        if (name.equals(targetDistrict))
        {
            return OptionalDouble.of(15.0 + 7.0 * Math.ceil(sameDistrictKm));
        }
        Double distance = distances.get(targetDistrict);
        return distance == null ? OptionalDouble.empty() : OptionalDouble.of(15.0 + 7.0 * Math.ceil(distance));
    }
}
