package edu.marmara.cse3063.foodflow.domain.models;


public class MenuItem
{

    private final String id;
    private String name;
    private String category;
    private double price;
    private boolean available = true;

    public MenuItem(String id, String name, String category, double price)
    {
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank.");
        }
        this.id = id;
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
        if (name == null)
        {
            throw new IllegalArgumentException("Name cannot be null.");
        }
        this.name = name;
    }

    public String getCategory()
    {
        return category;
    }

    public final void setCategory(String category)
    {
        if (category == null)
        {
            throw new IllegalArgumentException("Category cannot be null.");
        }
        this.category = category;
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
}
