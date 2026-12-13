package edu.marmara.cse3063.foodflow.domain.models;


/**
 * A line of an order with a copied item name and price.
 *
 * <p>GRASP Information Expert: computes its line total from copied name and price (BR-7, BR-17).
 */
public class OrderLine
{

    private final String itemName;
    private final double unitPrice;
    private final int quantity;
    private final double lineTotal;

    /** Creates an order line. */
    public OrderLine(String itemName, double unitPrice, int quantity)
    {
        if (itemName == null)
        {
            throw new IllegalArgumentException("Item name cannot be null.");
        }
        this.itemName = itemName;
        if (unitPrice <= 0.0 || quantity < 1)
        {
            throw new IllegalArgumentException("Unit price and quantity must be positive.");
        }
        this.unitPrice = unitPrice;
        this.quantity = quantity;
        this.lineTotal = unitPrice * quantity;
    }

    /** Returns the item name. */
    public String getItemName()
    {
        return itemName;
    }

    /** Returns the unit price. */
    public double getUnitPrice()
    {
        return unitPrice;
    }

    /** Returns the quantity. */
    public int getQuantity()
    {
        return quantity;
    }

    /** Returns unit price times quantity. */
    public double getLineTotal()
    {
        return lineTotal;
    }
}
