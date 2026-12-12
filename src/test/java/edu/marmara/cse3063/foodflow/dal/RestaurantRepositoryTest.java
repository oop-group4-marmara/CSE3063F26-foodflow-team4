package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Cart;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RestaurantRepositoryTest
{
    @Test
    void menuChangesAreVisibleOnSubsequentReads(@TempDir Path directory)
    {
        var repository = createRepository(directory);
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
    void rejectedChangesLeaveTheMenuIntact(@TempDir Path directory)
    {
        var repository = createRepository(directory);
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
        assertTrue(repository.findById("unknown").isEmpty());
    }

    @Test
    void readsKeepTheOwnerPinMinimumBasketAndOpeningHours(@TempDir Path directory)
    {
        var catalog = new JsonReferenceDataLoader(Path.of("data")).loadRestaurants();
        Restaurant original = catalog.get("R01");
        var database = TestDatabase.create(directory, catalog, List.of());
        Restaurant saved = new SqliteRestaurantRepository(database, catalog).findById("R01").orElseThrow();

        assertEquals(original.getOwnerPin(), saved.getOwnerPin());
        assertEquals(original.getMinimumBasket(), saved.getMinimumBasket());
        assertSame(original.getOpeningHours(), saved.getOpeningHours());
    }

    private static SqliteRestaurantRepository createRepository(Path directory)
    {
        var catalog = new JsonReferenceDataLoader(Path.of("data")).loadRestaurants();
        var database = TestDatabase.create(directory, catalog, List.of());
        return new SqliteRestaurantRepository(database, catalog);
    }

    private static MenuItem item(Restaurant restaurant, String id)
    {
        return restaurant.getMenuItems().stream().filter(item -> item.getId().equals(id)).findFirst().orElseThrow();
    }
}
