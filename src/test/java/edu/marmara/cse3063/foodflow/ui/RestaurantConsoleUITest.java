package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.MenuItem;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Locale;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class RestaurantConsoleUITest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);

    @TempDir
    private Path directory;

    private static final Restaurant TURKISH = new Restaurant(
            "R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0, new ArrayList<>(List.of(
                    new MenuItem("R01-01", "Lahmacun", "Main", 140.0),
                    new MenuItem("R01-02", "Adana Kebap", "Main", 260.0),
                    new MenuItem("R01-05", "Ayran", "Drink", 40.0))));
    private static final Restaurant VEGAN = new Restaurant(
            "R04", "Yeşil Tabak", "Vegan", null, "Kadıköy", 30.0);
    private static final Restaurant ITALIAN = new Restaurant(
            "R02", "Pizza Roma", "Italian", null, "Beşiktaş", 40.0);
    private static final List<Restaurant> CATALOG = List.of(TURKISH, VEGAN, ITALIAN);

    @Test
    @ResourceLock("java.util.Locale")
    void listsAllColumnsInCatalogOrderWithLocaleIndependentFeesAndKeepsTheCustomer()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        Locale original = Locale.getDefault();
        String output;
        try
        {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            output = run("1\n0\n0\n", restaurants);
        }
        finally
        {
            Locale.setDefault(original);
        }

        String table = screens(output).getFirst();
        assertTrue(table.contains("ID"));
        assertTrue(table.contains("Name"));
        assertTrue(table.contains("Cuisine"));
        assertTrue(table.contains("District"));
        assertTrue(table.contains("R01"));
        assertTrue(table.contains("Turkish"));
        assertTrue(table.contains("Kadıköy"));
        assertFalse(table.contains("25,00 TL"));
        assertTrue(table.indexOf("Kebapçı Mehmet") < table.indexOf("Yeşil Tabak"));
        assertTrue(table.indexOf("Yeşil Tabak") < table.indexOf("Pizza Roma"));
        assertEquals(1, restaurants.allCalls);
        assertEquals(2, occurrences(output, "Customer: Alice"));
    }

    @Test
    void emptyCatalogShowsItsOwnMessageAndStillAllowsBack()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(List.of());
        String output = run("1\n0\n0\n", restaurants);

        assertTrue(output.contains("No restaurants are available."));
        assertFalse(output.contains("No restaurants match the selected filters."));
        assertTrue(output.contains("1. Filter restaurants"));
        assertTrue(output.contains("2. Clear filters"));
        assertTrue(output.contains("0. Back"));
        assertEquals(2, occurrences(output, "Customer: Alice"));
    }

    @Test
    void completedFiltersReplacePreviousCriteriaAndClearRestoresAllRows()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        String output = run("1\n1\n Tur \n Kad \n1\nIta\n\n2\n0\n0\n", restaurants);

        assertEquals(4, restaurants.allCalls);
        List<String> screens = screens(output);
        assertEquals(4, screens.size());
        assertTrue(screens.get(1).contains("Cuisine: Tur | District: Kad"));
        assertTrue(screens.get(1).contains("Kebapçı Mehmet"));
        assertFalse(screens.get(1).contains("Pizza Roma"));
        assertTrue(screens.get(2).contains("Cuisine: Ita | District: All"));
        assertTrue(screens.get(2).contains("Pizza Roma"));
        assertFalse(screens.get(2).contains("Kebapçı Mehmet"));
        assertTrue(screens.get(3).contains("Cuisine: All | District: All"));
        assertTrue(screens.get(3).contains("Kebapçı Mehmet"));
        assertTrue(screens.get(3).contains("Pizza Roma"));
    }

    @Test
    void twoBlankCriteriaRestoreAllRestaurants()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        String output = run("1\n1\nTur\nKad\n1\n \t\n\u2003\n0\n0\n", restaurants);

        assertEquals(3, restaurants.allCalls);
        String lastScreen = screens(output).getLast();
        assertTrue(lastScreen.contains("Cuisine: All | District: All"));
        assertTrue(lastScreen.contains("Pizza Roma"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1\n 0 \n", "1\nIta\n 0 \n"})
    void cancellingEitherFilterPromptKeepsPreviousCriteriaAndResults(String cancelledAttempt)
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        String output = run("1\n1\nTur\nKad\n" + cancelledAttempt + "0\n0\n", restaurants);

        assertEquals(2, restaurants.allCalls);
        String lastScreen = screens(output).getLast();
        assertTrue(lastScreen.contains("Cuisine: Tur | District: Kad"));
        assertTrue(lastScreen.contains("Kebapçı Mehmet"));
        assertFalse(lastScreen.contains("Pizza Roma"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1\n", "1\n1\n", "1\n1\nTur\n"})
    void eofAtListOrEitherFilterPromptClosesNormallyWithoutApplyingPartialFilters(String script)
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);


        String output = run(script, restaurants);

        assertEquals(1, occurrences(output, "Goodbye."));
        assertEquals(1, restaurants.allCalls);
    }

    @Test
    void noMatchesKeepsFilterActionsUsableAndCanBeCleared()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        String output = run("1\n1\nRamen\nShibuya\n2\n0\n0\n", restaurants);

        String noMatches = screens(output).get(1);
        assertTrue(noMatches.contains("Cuisine: Ramen | District: Shibuya"));
        assertTrue(noMatches.contains("No restaurants match the selected filters."));
        assertFalse(noMatches.contains("No restaurants are available."));
        assertTrue(noMatches.contains("1. Filter restaurants"));
        assertTrue(noMatches.contains("2. Clear filters"));
        assertTrue(noMatches.contains("0. Back"));
        assertTrue(screens(output).getLast().contains("Kebapçı Mehmet"));
    }

    @Test
    void reenteringBrowseResetsTheFiltersAndQueriesTheWholeCatalog()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        String output = run("1\n1\nTur\nKad\n0\n1\n0\n0\n", restaurants);

        assertEquals(3, restaurants.allCalls);
        String lastScreen = screens(output).getLast();
        assertTrue(lastScreen.contains("Cuisine: All | District: All"));
        assertTrue(lastScreen.contains("Pizza Roma"));
        assertEquals(3, occurrences(output, "Customer: Alice"));
    }

    @Test
    void invalidListChoiceRetriesWithoutReloadingOrChangingCustomer()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);


        String output = run("1\n9\n0\n0\n", restaurants);

        assertTrue(output.contains("Please enter one of the available options."));
        assertEquals(1, restaurants.allCalls);
    }

    @Test
    @ResourceLock("java.util.Locale")
    void menuGroupsItemsByCategoryAndPrintsEveryPriceWithTwoDecimalsAndTl()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);
        Locale original = Locale.getDefault();
        String output;
        try
        {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            output = run("1\n3\nR01\n0\n0\n", restaurants);
        }
        finally
        {
            Locale.setDefault(original);
        }

        assertTrue(output.contains("3. View a menu"));
        assertTrue(output.contains("Menu - Kebapçı Mehmet"));
        assertTrue(output.contains("Lahmacun"));
        assertTrue(output.contains("140.00 TL"));
        assertTrue(output.contains("40.00 TL"));
        assertFalse(output.contains("140,00 TL"));
        // The two Main items share one heading, which is printed before the Drink heading.
        assertEquals(1, occurrences(output, "\nMain\n"));
        assertEquals(1, occurrences(output, "\nDrink\n"));
        assertTrue(output.indexOf("Adana Kebap") < output.indexOf("\nDrink\n"));
    }

    @Test
    void unknownRestaurantIdIsReportedAndTheCustomerCanViewAMenuAfterwards()
    {
        RecordingRestaurants restaurants = new RecordingRestaurants(CATALOG);

        String output = run("1\n3\nR99\n3\nR01\n0\n0\n", restaurants);

        assertTrue(output.contains("Error: No restaurant has the ID R99."));
        assertTrue(output.contains("Menu - Kebapçı Mehmet"));
        assertEquals(1, occurrences(output, "Goodbye."));
    }

    private String run(String script, IRestaurantRepository restaurants)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Scanner scanner = new Scanner("2\nalice@example.com\n" + script);
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8))
        {
            var database = TestDatabase.create(directory);
            SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
            customers.save(new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street")));
            Customer.setRepositories(customers, restaurants,
                    new SqliteOrderRepository(database, customers, restaurants), new JsonDistrictRepository());
            Restaurant.setRepository(restaurants);
            try (AuditLogger logger = new AuditLogger(directory.resolve("foodflow.log"), CLOCK))
            {
                new ConsoleUI(new ConsoleInput(scanner, output), output, CLOCK, logger).run();
            }
        }
        return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static List<String> screens(String output)
    {
        List<String> screens = new ArrayList<>();
        String[] parts = output.split("\nRestaurants\n", -1);
        for (int index = 1; index < parts.length; index++)
        {
            screens.add(parts[index]);
        }
        return screens;
    }

    private static int occurrences(String text, String part)
    {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    private static final class RecordingRestaurants extends TestRestaurantRepository
    {
        private int allCalls;

        private RecordingRestaurants(List<Restaurant> catalog)
        {
            super(catalog.toArray(Restaurant[]::new));
        }

        @Override
        public ArrayList<Restaurant> findAll()
        {
            allCalls++;
            return super.findAll();
        }
    }
}
