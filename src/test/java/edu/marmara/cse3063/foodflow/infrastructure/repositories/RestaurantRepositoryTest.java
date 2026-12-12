package edu.marmara.cse3063.foodflow.infrastructure.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Cart;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class RestaurantRepositoryTest
{
    @Test
    void menuChangesAreVisibleOnSubsequentReads() throws IOException
    {
        var repository = new RestaurantRepository();
        Restaurant.setRepository(repository);
        Restaurant restaurant = Restaurant.requireById("R01");
        MenuItem added = restaurant.addMenuItem("Soup", "Starter", 65);
        String id = added.getId();
        assertEquals(65, item(Restaurant.requireById("R01"), id).getPrice());

        restaurant.updateItemPrice(id, 70);
        assertEquals(70, item(Restaurant.requireById("R01"), id).getPrice());

        restaurant.setItemAvailability(id, false);
        Restaurant saved = Restaurant.findAll().stream().filter(r -> r.getId().equals("R01")).findFirst().orElseThrow();
        assertFalse(item(saved, id).isAvailable());
        assertThrows(IllegalStateException.class, () -> new Cart().addItem(saved, id, 1));
        added.setPrice(100);
        assertEquals(70, item(Restaurant.requireById("R01"), id).getPrice());
    }

    @Test
    void rejectedChangesLeaveTheMenuIntact() throws IOException
    {
        var repository = new RestaurantRepository();
        Restaurant.setRepository(repository);
        Restaurant restaurant = Restaurant.requireById("R01");
        MenuItem first = restaurant.getMenuItems().getFirst();
        double originalPrice = first.getPrice();
        assertThrows(IllegalArgumentException.class, () -> restaurant.updateItemPrice(first.getId(), 0));
        assertEquals(originalPrice, item(Restaurant.requireById("R01"), first.getId()).getPrice());
        assertThrows(IllegalArgumentException.class, () -> restaurant.setItemAvailability("missing", false));

        Restaurant unknown = new Restaurant("unknown", "Cafe", "Cafe", null, "Moda", 0);
        assertThrows(IllegalArgumentException.class, () -> unknown.addMenuItem("Tea", "Drink", 10));
        assertTrue(unknown.getMenuItems().isEmpty());
        assertNull(repository.getRestaurantById("unknown"));
    }

    private static MenuItem item(Restaurant restaurant, String id)
    {
        return restaurant.getMenuItems().stream().filter(item -> item.getId().equals(id)).findFirst().orElseThrow();
    }
}
