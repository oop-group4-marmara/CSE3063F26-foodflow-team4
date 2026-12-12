package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestaurantTest
{
    @BeforeEach
    void setUp()
    {
        Restaurant.setRepository(new TestRestaurantRepository(
                new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0),
                new Restaurant("R02", "Pizza Roma", "Italian", null, "Beşiktaş", 40.0),
                new Restaurant("R03", "Burger Station", "American", null, "Şişli", 35.0),
                new Restaurant("R04", "Yeşil Tabak", "Vegan", null, "Kadıköy", 30.0),
                new Restaurant("R05", "Dönerci Usta", "Turkish", null, "Üsküdar", 20.0),
                new Restaurant("R06", "Tatlı Durağı", "Dessert", null, "Ataşehir", 30.0)));
    }

    @Test
    void cuisineFilterMatchesSubstringsIgnoringCaseAndEdgeWhitespace()
    {
        assertEquals(List.of("R01", "R05"), ids(Restaurant.filter("  tUr  ", null)));
    }

    @Test
    void districtFilterMatchesSubstringsIgnoringCaseAndEdgeWhitespace()
    {
        assertEquals(List.of("R01", "R04"), ids(Restaurant.filter(null, "  KAD  ")));
    }

    @Test
    void bothFiltersMustMatchTheSameRestaurant()
    {
        assertEquals(List.of("R01"), ids(Restaurant.filter("tur", "kad")));
        assertTrue(Restaurant.filter("tur", "beşik").isEmpty());
    }

    @ParameterizedTest
    @MethodSource("unrestrictedCriteria")
    void absentCriteriaReturnTheWholeCatalogInItsOriginalOrder(String cuisine, String district)
    {
        assertEquals(List.of("R01", "R02", "R03", "R04", "R05", "R06"),
                ids(Restaurant.filter(cuisine, district)));
    }

    @Test
    void blankCriterionDoesNotRestrictTheOtherCriterion()
    {
        assertEquals(List.of("R01", "R05"), ids(Restaurant.filter("Tur", " \t ")));
        assertEquals(List.of("R02"), ids(Restaurant.filter("\u2003", "beşik")));
    }

    @Test
    void unmatchedFilterReturnsAnEmptyList()
    {
        assertTrue(Restaurant.filter("Japanese", null).isEmpty());
        assertTrue(Restaurant.filter(null, "AnUnknownDistrict").isEmpty());
    }

    @Test
    void matchingHandlesTurkishCaseWithoutRemovingAccents()
    {
        assertEquals(List.of("R01", "R04"), ids(Restaurant.filter(null, "KADIKÖY")));
        assertEquals(List.of("R03"), ids(Restaurant.filter(null, "şİŞ")));
        assertTrue(Restaurant.filter(null, "Kadikoy").isEmpty());
    }

    @Test
    void specialCharactersAreLiteralRatherThanRegularExpressions()
    {
        Restaurant.setRepository(new TestRestaurantRepository(
                new Restaurant("R99", "Literal Cafe", "A+B", null, "C.D", 10.0)));

        assertEquals(List.of("R99"), ids(Restaurant.filter("A+", ".")));
        assertTrue(Restaurant.filter("A.*", null).isEmpty());
    }

    @Test
    void eachNewFilterQueriesTheFullCatalogInsteadOfNarrowingPreviousResults()
    {
        assertEquals(List.of("R01", "R05"), ids(Restaurant.filter("tur", null)));
        assertEquals(List.of("R02"), ids(Restaurant.filter("ital", null)));
        assertEquals(List.of("R01", "R02", "R03", "R04", "R05", "R06"),
                ids(Restaurant.findAll()));
    }

    @Test
    void menuGroupsTheItemsByCategoryInCatalogOrder()
    {
        useRestaurantWithMenu();
        Restaurant menu = Restaurant.requireById("R01");

        assertEquals(List.of("Main", "Drink"), List.copyOf(menu.getItemsByCategory().keySet()));
        assertEquals(List.of("Lahmacun", "Adana Kebap"), names(menu, "Main"));
        assertEquals(List.of("Ayran"), names(menu, "Drink"));
    }

    @Test
    void menuCarriesTheRestaurantNameAndItsDeliveryFee()
    {
        useRestaurantWithMenu();
        Restaurant menu = Restaurant.requireById("R01");

        assertEquals("R01", menu.getId());
        assertEquals("Kebapçı Mehmet", menu.getName());
        assertEquals(25.0, menu.getDeliveryFee());
        assertEquals(140.0, menu.getItemsByCategory().get("Main").getFirst().getPrice());
    }

    @Test
    void unknownRestaurantIdIsRefusedWithAMessageTheUiCanShow()
    {
        IllegalArgumentException refusal =
                assertThrows(IllegalArgumentException.class, () -> Restaurant.requireById("R99"));

        assertEquals("No restaurant has the ID R99.", refusal.getMessage());
    }

    @Test
    void blankRestaurantIdIsRefused()
    {
        assertThrows(IllegalArgumentException.class, () -> Restaurant.requireById(null));
        assertThrows(IllegalArgumentException.class, () -> Restaurant.requireById("   "));
    }

    // BR-10. 2026-11-20 is a Friday.
    @ParameterizedTest
    @CsvSource({
            "2026-11-20T10:59, false",  // Friday, before opening
            "2026-11-20T11:00, true",   // opening time is included
            "2026-11-20T23:30, true",
            "2026-11-21T01:30, true",   // Saturday, still Friday's interval
            "2026-11-21T02:00, false",  // closing time is excluded
            "2026-11-22T12:00, true",   // Sunday
            "2026-11-22T22:00, false",
            "2026-11-23T01:30, false",  // Monday: Sunday did not run past midnight
            "2026-11-24T12:00, false"}) // Tuesday has no entry
    void restaurantIsOpenOnlyWithinItsHours(String moment, boolean open)
    {
        assertEquals(open, restaurantWithHours().isOpen(clockAt(moment)));
    }

    // BR-10: the week wraps from Sunday night into Monday morning.
    @Test
    void sundayNightIntervalRunsIntoMonday()
    {
        OpeningHours hours = new OpeningHours(Map.of(DayOfWeek.SUNDAY, range("18:00", "02:00")));

        assertTrue(hours.isOpen(clockAt("2026-11-23T01:59")));
        assertFalse(hours.isOpen(clockAt("2026-11-22T01:00")));
    }

    // BR-17
    @Test
    void priceChangeUpdatesTheMenuAndIsSaved()
    {
        FakeRestaurants repository = new FakeRestaurants(restaurantWithHours());
        Restaurant.setRepository(repository);

        repository.restaurant.updateItemPrice("R03-01", 310.0);

        assertEquals(310.0, repository.restaurant.getMenuItems().getFirst().getPrice());
        assertEquals(1, repository.saves);
    }

    // BR-17
    @Test
    void itemCanBeMarkedUnavailableAndAvailableAgain()
    {
        FakeRestaurants repository = new FakeRestaurants(restaurantWithHours());
        Restaurant.setRepository(repository);
        Restaurant restaurant = repository.restaurant;

        restaurant.setItemAvailability("R03-01", false);
        assertFalse(restaurant.getMenuItems().getFirst().isAvailable());

        restaurant.setItemAvailability("R03-01", true);
        assertTrue(restaurant.getMenuItems().getFirst().isAvailable());
        assertEquals(2, repository.saves);
    }

    // BR-17: a change that cannot be stored must not stay in memory.
    @Test
    void failedSaveLeavesTheMenuUnchanged()
    {
        FakeRestaurants repository = new FakeRestaurants(restaurantWithHours());
        repository.failOnSave = true;
        Restaurant.setRepository(repository);
        Restaurant restaurant = repository.restaurant;

        assertThrows(IllegalStateException.class, () -> restaurant.updateItemPrice("R03-01", 999.0));
        assertThrows(IllegalStateException.class, () -> restaurant.setItemAvailability("R03-01", false));
        assertThrows(IllegalStateException.class, () -> restaurant.addMenuItem("Fries", "Side", 90.0));

        assertEquals(1, restaurant.getMenuItems().size());
        assertEquals(290.0, restaurant.getMenuItems().getFirst().getPrice());
        assertTrue(restaurant.getMenuItems().getFirst().isAvailable());
    }

    @Test
    void invalidMenuChangesAreRefusedAndNotSaved()
    {
        FakeRestaurants repository = new FakeRestaurants(restaurantWithHours());
        Restaurant.setRepository(repository);
        Restaurant restaurant = repository.restaurant;

        assertThrows(IllegalArgumentException.class, () -> restaurant.updateItemPrice("R03-01", 0.0));
        assertThrows(IllegalArgumentException.class, () -> restaurant.updateItemPrice("R03-99", 10.0));
        assertThrows(IllegalArgumentException.class, () -> restaurant.addMenuItem("  ", "Side", 90.0));
        assertEquals(0, repository.saves);
    }

    @Test
    void ownerLogsInOnlyWithTheRightPin()
    {
        Restaurant.setRepository(new FakeRestaurants(restaurantWithHours()));

        assertTrue(Restaurant.authenticateOwner("R03", "5560").isPresent());
        assertTrue(Restaurant.authenticateOwner("R03", "0000").isEmpty());
        assertTrue(Restaurant.authenticateOwner("R99", "5560").isEmpty());
    }

    private static Restaurant restaurantWithHours()
    {
        OpeningHours hours = new OpeningHours(Map.of(
                DayOfWeek.FRIDAY, range("11:00", "02:00"),
                DayOfWeek.SUNDAY, range("12:00", "22:00")));
        return new Restaurant("R03", "Burger Station", "American", null, "Şişli", 35.0,
                List.of(new MenuItem("R03-01", "Classic Burger", "Burger", 290.0)), "5560", 200.0, hours);
    }

    private static OpeningHours.TimeRange range(String start, String end)
    {
        return new OpeningHours.TimeRange(LocalTime.parse(start), LocalTime.parse(end));
    }

    private static Clock clockAt(String moment)
    {
        return Clock.fixed(LocalDateTime.parse(moment).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }

    /** Test double holding one restaurant; counts saves and can be told to fail. */
    private static final class FakeRestaurants implements IRestaurantRepository
    {
        private final Restaurant restaurant;
        private int saves;
        private boolean failOnSave;

        private FakeRestaurants(Restaurant restaurant)
        {
            this.restaurant = restaurant;
        }

        @Override
        public Optional<Restaurant> findById(String id)
        {
            return restaurant.getId().equals(id) ? Optional.of(restaurant) : Optional.empty();
        }

        @Override
        public List<Restaurant> findAll()
        {
            return List.of(restaurant);
        }

        @Override
        public void save(Restaurant saved)
        {
            if (failOnSave)
            {
                throw new IllegalStateException("Disk full");
            }
            saves++;
        }
    }

    @Test
    void isOpenHandlesRegularOvernightAndMissingDaySchedules()
    {
        OpeningHours schedule = new OpeningHours(Map.of(
                DayOfWeek.FRIDAY, new OpeningHours.TimeRange(LocalTime.of(10, 0), LocalTime.of(22, 0)),
                DayOfWeek.SATURDAY, new OpeningHours.TimeRange(LocalTime.of(18, 0), LocalTime.of(2, 0))));
        Restaurant place = new Restaurant("R10", "Night Kitchen", "Turkish", null, "Kadıköy", 25.0,
                new ArrayList<>(), null, 100.0, schedule);

        assertThrows(IllegalArgumentException.class, () -> place.isOpen(null));

        // 2026-12-11 is Friday
        assertFalse(place.isOpen(clockAt("2026-12-11T09:59:00")));
        assertTrue(place.isOpen(clockAt("2026-12-11T10:00:00")));
        assertFalse(place.isOpen(clockAt("2026-12-11T22:00:00")));

        // 2026-12-12 is Saturday (18:00 -> Sunday 02:00)
        assertFalse(place.isOpen(clockAt("2026-12-12T17:59:00")));
        assertTrue(place.isOpen(clockAt("2026-12-12T23:30:00")));

        // 2026-12-13 is Sunday (no Sunday entry, but Saturday overnight carries into 01:59)
        assertTrue(place.isOpen(clockAt("2026-12-13T01:59:00")));
        assertFalse(place.isOpen(clockAt("2026-12-13T02:00:00")));
        assertFalse(place.isOpen(clockAt("2026-12-13T12:00:00")));
    }

    private static List<String> names(Restaurant menu, String category)
    {
        return menu.getItemsByCategory().get(category).stream().map(MenuItem::getName).toList();
    }

    private static void useRestaurantWithMenu()
    {
        ArrayList<MenuItem> menuItems = new ArrayList<>(List.of(
                new MenuItem("R01-01", "Lahmacun", "Main", 140.0),
                new MenuItem("R01-05", "Ayran", "Drink", 40.0),
                new MenuItem("R01-02", "Adana Kebap", "Main", 260.0)));
        Restaurant.setRepository(new TestRestaurantRepository(
                new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0, menuItems)));
    }

    private static Stream<Arguments> unrestrictedCriteria()
    {
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of("", ""),
                Arguments.of(" \t ", "\u2003"),
                Arguments.of(null, " "),
                Arguments.of(" ", null));
    }

    private static List<String> ids(List<Restaurant> restaurants)
    {
        return restaurants.stream().map(Restaurant::getId).toList();
    }
}