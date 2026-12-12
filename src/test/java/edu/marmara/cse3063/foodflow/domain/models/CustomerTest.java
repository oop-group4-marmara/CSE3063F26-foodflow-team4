package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@Tag("fast")
public class CustomerTest
{
    private SqliteCustomerRepository repository;

    @BeforeEach
    public void setUp(@TempDir Path directory)
    {
        var database = TestDatabase.create(directory);
        repository = new SqliteCustomerRepository(database);
        var restaurants = new TestRestaurantRepository();
        Customer.setRepositories(repository, restaurants,
                new SqliteOrderRepository(database, repository, restaurants), new JsonDistrictRepository());
    }

    @Test
    @DisplayName("Valid registration stores the customer")
    void testValidRegistration()
    {
        Customer customer = Customer.register("  Alice   Smith  ", " ALICE@example.com ", "Kadıköy", "Moda st.");

        assertEquals("Alice Smith", customer.getName());
        assertEquals("alice@example.com", customer.getEmail());
        assertEquals("Kadıköy", customer.getAddress().district());
        assertEquals("Moda st.", customer.getAddress().street());
        assertTrue(repository.findByEmail("alice@example.com").isPresent());
        Customer saved = Customer.findByEmail("alice@example.com").orElseThrow();
        assertEquals(customer.getName(), saved.getName());
        assertEquals(customer.getEmail(), saved.getEmail());
        assertEquals(customer.getAddress(), saved.getAddress());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not-an-email", "user@", "@example.com"})
    @DisplayName("Invalid email is rejected without creating a customer")
    void testInvalidEmailRejection(String email)
    {
        assertThrows(IllegalArgumentException.class,
                () -> Customer.register("John Doe", email, "District", "Street"));

        assertFalse(repository.findByEmail(email).isPresent());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "cihangir", "user@", "@example.com"})
    void registrationEmailValidationRejectsInvalidEmailWithoutSaving(String email)
    {
        assertThrows(IllegalArgumentException.class, () -> Customer.validateRegistrationEmail(email));

        assertFalse(repository.findByEmail(email).isPresent());
    }

    @Test
    void registrationEmailValidationDoesNotCreateACustomer()
    {
        Customer.validateRegistrationEmail(" ALICE@example.com ");

        assertFalse(repository.findByEmail("alice@example.com").isPresent());
    }

    @Test
    void registrationEmailValidationRejectsDuplicateWithoutChangingOriginalCustomer()
    {
        Customer.register("Alice", "alice@example.com", "District", "Street");

        assertThrows(IllegalStateException.class,
                () -> Customer.validateRegistrationEmail(" ALICE@EXAMPLE.COM "));

        assertEquals("Alice", Customer.loginExisting("alice@example.com").getName());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "A", "John123", "AVeryLongNameThatExceedsTheMaximumAllowedLengthOfFiftyCharacters"})
    @DisplayName("Invalid name is rejected without saving the customer")
    void testInvalidNameRejection(String name)
    {
        assertThrows(IllegalArgumentException.class,
                () -> Customer.register(name, "user@example.com", "District", "Street"));

        assertFalse(repository.findByEmail("user@example.com").isPresent());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    @DisplayName("Invalid district is rejected without saving the customer")
    void testInvalidDistrictRejection(String district)
    {
        assertThrows(IllegalArgumentException.class,
                () -> Customer.register("John Doe", "user@example.com", district, "Street"));

        assertFalse(repository.findByEmail("user@example.com").isPresent());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    @DisplayName("Invalid street is rejected without saving the customer")
    void testInvalidStreetRejection(String street)
    {
        assertThrows(IllegalArgumentException.class,
                () -> Customer.register("John Doe", "user@example.com", "District", street));

        assertFalse(repository.findByEmail("user@example.com").isPresent());
    }

    @Test
    @DisplayName("Duplicate email cannot overwrite the original customer")
    void testDuplicateEmailRejection()
    {
        Customer.register("First User", "user@example.com", "District", "Street");

        assertThrows(IllegalStateException.class,
                () -> Customer.register("Second User", " USER@EXAMPLE.COM ", "District2", "Street2"));

        assertEquals("First User", Customer.loginExisting("user@example.com").getName());
    }

    @Test
    @DisplayName("Existing customer login accepts case and whitespace differences")
    void testExistingCustomerLogin()
    {
        Customer.register("Bob", "bob@example.com", "Beşiktaş", "Çarşı st.");

        Customer loggedIn = Customer.loginExisting(" BOB@EXAMPLE.COM ");

        assertEquals("Bob", loggedIn.getName());
        assertEquals("bob@example.com", loggedIn.getEmail());
    }

    @Test
    @DisplayName("Unknown email is refused")
    void testUnknownEmailLogin()
    {
        assertThrows(IllegalArgumentException.class,
                () -> Customer.loginExisting("nonexistent@example.com"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void testEmptyLoginEmailRejection(String email)
    {
        assertThrows(IllegalArgumentException.class, () -> Customer.loginExisting(email));
    }

    @Test
    @ResourceLock("java.util.Locale")
    @DisplayName("Email identity is independent of the Turkish default locale")
    void testTurkishLocaleEmailNormalization()
    {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            Customer customer = Customer.register("Alice", "ALICE@EXAMPLE.COM", "District", "Street");
            assertEquals("alice@example.com", customer.getEmail());

            assertEquals("Alice", Customer.loginExisting("alice@example.com").getName());
            assertThrows(IllegalStateException.class,
                    () -> Customer.register("Other User", "ALICE@EXAMPLE.COM", "District", "Street"));
        } finally {
            Locale.setDefault(original);
        }
    }
}
