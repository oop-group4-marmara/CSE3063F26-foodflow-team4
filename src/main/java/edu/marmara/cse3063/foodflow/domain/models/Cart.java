package edu.marmara.cse3063.foodflow.domain.models;

import java.util.ArrayList;

/**
 * The customer's in-memory cart. It holds items from one restaurant only.
 *
 * <p>GRASP Creator: contains and creates CartLine.
 * GRASP Information Expert: knows its lines, so it computes the subtotal.
 */
public class Cart
{
    private Restaurant restaurant;
    private final ArrayList<CartLine> lines = new ArrayList<>();

    /** Returns the restaurant of the cart, or null if the cart is empty. */
    public Restaurant getRestaurant()
    {
        return restaurant;
    }

    /** Returns a copy of the cart lines. */
    public ArrayList<CartLine> getLines()
    {
        return new ArrayList<>(lines);
    }

    /** Returns true if the cart has no lines. */
    public boolean isEmpty()
    {
        return lines.isEmpty();
    }

    /** Returns the cart lines, or throws if the cart is empty. */
    public ArrayList<CartLine> viewItems()
    {
        if (lines.isEmpty()) throw new IllegalStateException("The cart is empty.");
        return getLines();
    }

    /** Adds an item or increases its quantity (max 20, one restaurant only). */
    public void addItem(Restaurant source, String itemId, int quantity)
    {
        if (source == null) throw new IllegalArgumentException("Restaurant doesn't exist!");
        MenuItem item = source.requireMenuItem(itemId);
        if (!item.isAvailable()) throw new IllegalStateException("Menu item is unavailable.");
        if (quantity < 1 || quantity > CartLine.MAX_QUANTITY)
        {
            throw new IllegalArgumentException("Quantity must be between 1 and 20.");
        }
        if (restaurant != null && !restaurant.getId().equals(source.getId()))
        {
            throw new IllegalStateException("Adding an item from another restaurant is refused. Please empty the cart to continue.");
        }
        for (CartLine line : lines)
        {
            MenuItem lineItem = line.getMenuItem();
            if (lineItem.getId().equals(item.getId()))
            {
                int total = line.getQuantity() + quantity;
                if (total > CartLine.MAX_QUANTITY)
                {
                    throw new IllegalArgumentException("Cannot add item. Total quantity would exceed the maximum limit of 20.");
                }
                line.setQuantity(total);
                return;
            }
        }
        lines.add(new CartLine(item, quantity));
        restaurant = source;
    }

    /** Sets the quantity of a line. Quantity 0 removes the line. */
    public void changeQuantity(String itemId, int quantity)
    {
        if (quantity > CartLine.MAX_QUANTITY) throw new IllegalArgumentException("Quantity can't be higher than 20!");
        if (quantity < 0) throw new IllegalArgumentException("Quantity can't be lower than 0!");
        CartLine line = requireLine(itemId);
        if (quantity == 0) removeLine(line);
        else line.setQuantity(quantity);
    }

    /** Decreases the quantity by one, or removes the line if it was 1. */
    public void removeItem(String itemId)
    {
        CartLine line = requireLine(itemId);
        if (line.getQuantity() == 1) removeLine(line);
        else line.setQuantity(line.getQuantity() - 1);
    }

    private CartLine requireLine(String id)
    {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Item Id can't be null!");
        String itemId = id.strip();
        return lines.stream().filter(line -> line.getMenuItem().getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Item not found in cart!"));
    }

    private void removeLine(CartLine line)
    {
        lines.remove(line);
        if (lines.isEmpty()) restaurant = null;
    }

    /** Removes all lines from the cart. */
    public void emptyCart()
    {
        lines.clear();
        restaurant = null;
    }

    /** Returns the sum of all line totals. */
    public double getSubtotal()
    {
        double subtotal = 0.0;
        for (CartLine line : lines)
        {
            subtotal += line.getLineTotal();
        }
        return subtotal;
    }

    // BR-17: repository results are detached. Refresh by ID, preserving quantities.
    void refreshFrom(Restaurant current)
    {
        ArrayList<CartLine> refreshed = new ArrayList<>();
        for (CartLine line : lines)
        {
            MenuItem item = current.requireMenuItem(line.getMenuItem().getId());
            refreshed.add(new CartLine(item, line.getQuantity()));
        }
        lines.clear();
        lines.addAll(refreshed);
        restaurant = current;
    }
}
