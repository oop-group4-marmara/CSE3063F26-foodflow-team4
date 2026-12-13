package edu.marmara.cse3063.foodflow.domain.models;

/** A delivery address made of a district and a street. */
public record Address(String district, String street)
{
    /** Rejects an empty district or street. */
    public Address
    {
        if (district == null || district.isBlank())
        {
            throw new IllegalArgumentException("District cannot be empty.");
        }
        if (street == null || street.isBlank())
        {
            throw new IllegalArgumentException("Street cannot be empty.");
        }
    }
}
