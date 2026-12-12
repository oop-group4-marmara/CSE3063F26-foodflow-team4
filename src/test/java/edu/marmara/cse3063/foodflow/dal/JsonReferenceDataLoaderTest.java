package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.District;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonReferenceDataLoaderTest
{
    private static final Path DATA = Path.of("data");
    private static final Clock MONDAY_NOON = Clock.fixed(Instant.parse("2026-11-16T12:00:00Z"), ZoneOffset.UTC);
    private static final Clock TUESDAY_NOON = Clock.fixed(Instant.parse("2026-11-17T12:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void loadsAllRestaurantsAndMenuItems()
    {
        Map<String, Restaurant> restaurants = new JsonReferenceDataLoader(DATA).loadRestaurants();

        int items = 0;
        for (Restaurant restaurant : restaurants.values())
        {
            items += restaurant.getMenuItems().size();
            assertTrue(restaurant.getMinimumBasket() >= 0.0);
            assertTrue(restaurant.isOpen(MONDAY_NOON));
        }
        assertEquals(6, restaurants.size());
        assertEquals(35, items);
    }

    @Test
    void loadsRestaurantMinimumBasketAndOpeningHours() throws Exception
    {
        Files.writeString(tempDir.resolve("restaurants.json"), """
                {
                  "restaurants": [
                    {
                      "id": "R01",
                      "name": "Test Kitchen",
                      "cuisine": "Turkish",
                      "district": "Kadıköy",
                      "deliveryFee": 25.0,
                      "minimumBasket": 150.0,
                      "openingHours": {
                        "MONDAY": "09:00-22:00",
                        "TUESDAY": null
                      },
                      "menu": [
                        { "id": "M1", "name": "Kebap", "category": "Main", "price": 180.0 }
                      ]
                    }
                  ]
                }
                """);

        Map<String, Restaurant> restaurants = new JsonReferenceDataLoader(tempDir).loadRestaurants();
        Restaurant loaded = restaurants.get("R01");

        assertEquals(150.0, loaded.getMinimumBasket());
        assertTrue(loaded.isOpen(MONDAY_NOON));
        assertFalse(loaded.isOpen(TUESDAY_NOON));
    }

    @Test
    void negativeMinimumBasketIsRefused() throws Exception
    {
        Files.writeString(tempDir.resolve("restaurants.json"), """
                {
                  "restaurants": [
                    {
                      "id": "R01",
                      "name": "Test Kitchen",
                      "cuisine": "Turkish",
                      "district": "Kadıköy",
                      "deliveryFee": 25.0,
                      "minimumBasket": -10.0,
                      "openingHours": {},
                      "menu": []
                    }
                  ]
                }
                """);

        assertThrows(UncheckedIOException.class, () -> new JsonReferenceDataLoader(tempDir).loadRestaurants());
    }

    @Test
    void loadsDistrictsWithDistancesInBothDirections()
    {
        Map<String, District> districts = new JsonReferenceDataLoader(DATA).loadDistricts();

        assertEquals(6, districts.size());
        assertEquals(5.2, districts.get("Kadıköy").distances().get("Üsküdar"));
        assertEquals(5.2, districts.get("Üsküdar").distances().get("Kadıköy"));
        assertEquals(2.0, districts.get("Kadıköy").sameDistrictKm());
    }

    @Test
    void loadsCouriersAsOfflineWithoutJobs()
    {
        List<Courier> couriers = new JsonReferenceDataLoader(DATA).loadCouriers();

        assertEquals(6, couriers.size());
        assertEquals("C01", couriers.get(0).getId());
        assertEquals("Ahmet Kaya", couriers.get(0).getName());
        for (Courier courier : couriers)
        {
            assertFalse(courier.isOnline());
            assertFalse(courier.getActiveOrderId().isPresent());
        }
    }

    @Test
    void missingFileIsRefused()
    {
        JsonReferenceDataLoader loader = new JsonReferenceDataLoader(tempDir);

        assertThrows(UncheckedIOException.class, loader::loadCouriers);
    }

    @Test
    void malformedJsonIsRefused() throws Exception
    {
        Files.writeString(tempDir.resolve("couriers.json"), "{ \"couriers\": [ ");

        assertThrows(UncheckedIOException.class, () -> new JsonReferenceDataLoader(tempDir).loadCouriers());
    }

    @Test
    void distanceToUnknownDistrictIsRefused() throws Exception
    {
        Files.writeString(tempDir.resolve("districts.json"), """
                { "districts": ["Kadıköy", "Üsküdar"], "sameDistrictKm": 2.0,
                  "distances": [ { "a": "Kadıköy", "b": "Atlantis", "km": 3.0 } ] }
                """);

        assertThrows(UncheckedIOException.class, () -> new JsonReferenceDataLoader(tempDir).loadDistricts());
    }

    @Test
    void missingDistancePairIsRefused() throws Exception
    {
        Files.writeString(tempDir.resolve("districts.json"), """
                { "districts": ["Kadıköy", "Üsküdar", "Şişli"], "sameDistrictKm": 2.0,
                  "distances": [ { "a": "Kadıköy", "b": "Üsküdar", "km": 5.2 } ] }
                """);

        assertThrows(UncheckedIOException.class, () -> new JsonReferenceDataLoader(tempDir).loadDistricts());
    }
}