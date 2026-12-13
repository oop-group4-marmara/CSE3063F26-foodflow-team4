package edu.marmara.cse3063.foodflow.domain.models;


/**
 * One menu item and its quantity in the cart.
 *
 * <p>GRASP Information Expert: line total from its item price and quantity.
 */
public class CartLine
{
    static final int MAX_QUANTITY = 20;

    private final MenuItem menuItem;
    private int quantity;

    /** Creates a line with a quantity between 1 and 20. */
    public CartLine(MenuItem menuItem, int quantity)
    {
        setQuantity(quantity);
        if (menuItem == null)
        {
            throw new IllegalArgumentException("Menu item cannot be null.");
        }
        this.menuItem = menuItem;
    }

    /** Returns the menu item of this line. */
    public MenuItem getMenuItem()
    {
        return menuItem;
    }

    /** Returns the quantity. */
    public int getQuantity()
    {
        return quantity;
    }

    /** Changes the quantity (1 to 20). */
    public final void setQuantity(int quantity)
    {
        if (quantity < 1 || quantity > MAX_QUANTITY)
        {
            throw new IllegalArgumentException("Quantity must be between 1 and " + MAX_QUANTITY + ".");
        }
        this.quantity = quantity;
    }

    /** Returns price times quantity. */
    public double getLineTotal()
    {
        return menuItem.getPrice() * quantity;
    }

}
