package edu.marmara.cse3063.foodflow.domain.models;

import java.util.ArrayList;

public class Cart
{
    private Restaurant restaurant;
    private final ArrayList<CartLine> lines = new ArrayList<>();

    public Restaurant getRestaurant()
    {
        return restaurant;
    }

    public ArrayList<CartLine> getLines()
    {
        return new ArrayList<>(lines);
    }

    public boolean isEmpty()
    {
        return lines.isEmpty();
    }

    public ArrayList<CartLine> viewItems()
    {
        if (lines.isEmpty()) throw new IllegalStateException("The cart is empty.");
        return getLines();
    }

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

    public void changeQuantity(String itemId, int quantity)
    {
        if (quantity > CartLine.MAX_QUANTITY) throw new IllegalArgumentException("Quantity can't be higher than 20!");
        if (quantity < 0) throw new IllegalArgumentException("Quantity can't be lower than 0!");
        CartLine line = requireLine(itemId);
        if (quantity == 0) removeLine(line);
        else line.setQuantity(quantity);
    }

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

    public void emptyCart()
    {
        lines.clear();
        restaurant = null;
    }

    public double getDeliveryFee()
    {
        return restaurant == null ? 0.0 : restaurant.getDeliveryFee();
    }

    public double getSubtotal()
    {
        double subtotal = 0.0;
        for (CartLine line : lines)
        {
            subtotal += line.getLineTotal();
        }
        return subtotal;
    }

    public double getTotal()
    {
        return getSubtotal() + getDeliveryFee();
    }
}
