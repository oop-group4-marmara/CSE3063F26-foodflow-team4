package edu.marmara.cse3063.foodflow.domain.models;


/** A menu item of a restaurant. */
public class MenuItem
{

    private final String id;
    private String name;
    private String category;
    private double price;
    private boolean available = true;

    /** Creates a menu item with a positive price. */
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

    /** Returns the item ID. */
    public String getId()
    {
        return id;
    }

    /** Returns the item name. */
    public String getName()
    {
        return name;
    }

    /** Changes the item name. */
    public final void setName(String name)
    {
        this.name = requireText(name, "name");
    }

    /** Returns the item category. */
    public String getCategory()
    {
        return category;
    }

    /** Changes the item category. */
    public final void setCategory(String category)
    {
        this.category = requireText(category, "category");
    }

    /** Returns the item price. */
    public double getPrice()
    {
        return price;
    }

    /** Changes the item price. */
    public final void setPrice(double price)
    {
        if (!Double.isFinite(price) || price <= 0.0)
        {
            throw new IllegalArgumentException("Price must be positive");
        }
        this.price = price;
    }

    /** Returns true if the item can be ordered. */
    public boolean isAvailable()
    {
        return available;
    }

    /** Marks the item available or unavailable. */
    public void setAvailable(boolean available)
    {
        this.available = available;
    }


    private static String requireText(String value, String fieldName)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        return value;
    }
}
