package edu.marmara.cse3063.foodflow.domain.models;

import java.util.Objects;

public class MenuItem
{

    private final String id;
    private String name;
    private String category;
    private double price;
    private boolean available = true;

    public MenuItem(String id, String name, String category, double price)
    {
        this.id = Objects.requireNonNull(id, "id");
        if (id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank.");
        }
        setName(name);
        setCategory(category);
        setPrice(price);
    }

    public String getId()
    {
        return id;
    }

    public String getName()
    {
        return name;
    }

    public final void setName(String name)
    {
        this.name = requireText(name, "name");
    }

    public String getCategory()
    {
        return category;
    }

    public final void setCategory(String category)
    {
        this.category = requireText(category, "category");
    }

    public double getPrice()
    {
        return price;
    }

    public final void setPrice(double price)
    {
        if (!Double.isFinite(price) || price <= 0.0)
        {
            throw new IllegalArgumentException("Price must be positive");
        }
        this.price = price;
    }

    public boolean isAvailable()
    {
        return available;
    }

    public void setAvailable(boolean available)
    {
        this.available = available;
    }


    private static String requireText(String value, String fieldName)
    {
        if (Objects.requireNonNull(value, fieldName).isBlank())
        {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        return value;
    }
}
