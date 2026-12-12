package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    @Test
    void isOpenHandlesRegularOvernightAndMissingDaySchedules()
    {
        Map<DayOfWeek, Restaurant.OpeningHours> schedule = Map.of(
                DayOfWeek.FRIDAY, new Restaurant.OpeningHours(LocalTime.of(10, 0), LocalTime.of(22, 0)),
                DayOfWeek.SATURDAY, new Restaurant.OpeningHours(LocalTime.of(18, 0), LocalTime.of(2, 0)));
        Restaurant place = new Restaurant("R10", "Night Kitchen", "Turkish", null, "Kadıköy", 25.0,
                100.0, schedule, new ArrayList<>());

        assertThrows(IllegalArgumentException.class, () -> place.isOpen(null));

        // 2026-12-11 is Friday
        assertFalse(place.isOpen(clockAt("2026-12-11T09:59:00Z")));
        assertTrue(place.isOpen(clockAt("2026-12-11T10:00:00Z")));
        assertFalse(place.isOpen(clockAt("2026-12-11T22:00:00Z")));

        // 2026-12-12 is Saturday (18:00 -> Sunday 02:00)
        assertFalse(place.isOpen(clockAt("2026-12-12T17:59:00Z")));
        assertTrue(place.isOpen(clockAt("2026-12-12T23:30:00Z")));

        // 2026-12-13 is Sunday (no Sunday entry, but Saturday overnight carries into 01:59)
        assertTrue(place.isOpen(clockAt("2026-12-13T01:59:00Z")));
        assertFalse(place.isOpen(clockAt("2026-12-13T02:00:00Z")));
        assertFalse(place.isOpen(clockAt("2026-12-13T12:00:00Z")));
    }

    private static Clock clockAt(String isoInstant)
    {
        return Clock.fixed(Instant.parse(isoInstant), ZoneOffset.UTC);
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