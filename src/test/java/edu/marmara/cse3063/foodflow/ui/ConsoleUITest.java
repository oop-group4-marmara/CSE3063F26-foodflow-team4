package edu.marmara.cse3063.foodflow.ui;

import edu.marmara.cse3063.foodflow.dal.DatabaseManager;
import edu.marmara.cse3063.foodflow.dal.TestDatabase;
import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.TestRestaurantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Scanner;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class ConsoleUITest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T18:30:00Z"), ZoneOffset.UTC);

    @TempDir
    Path logs;

    private DatabaseManager database;

    @BeforeEach
    void setUp(@TempDir Path directory)
    {
        database = TestDatabase.create(directory);
    }

    @Test
    void welcomeMenuRetriesUnknownOptionsThenExits()
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        String output = run("9\n0\n", customers);

        assertTrue(output.contains("1. Register a new customer"));
        assertTrue(output.contains("2. Continue with an existing e-mail"));
        assertTrue(output.contains("Please enter one of the available options."));
        assertEquals(1, occurrences(output, "Goodbye."));
        assertEquals(0, customers.registrationCalls);
        assertEquals(0, customers.loginCalls);
    }

    @Test
    void completedRegistrationSavesCustomerDetailsAndOpensCustomerMenu()
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        String output = run("1\nBob Smith\nbob@example.com\nKadıköy\nModa Street\n9\n0\n", customers);

        assertEquals(1, customers.registrationCalls);
        assertEquals("Bob Smith", customers.registration.getName());
        assertEquals("bob@example.com", customers.registration.getEmail());
        assertEquals("Kadıköy", customers.registration.getAddress().district());
        assertEquals("Moda Street", customers.registration.getAddress().street());
        assertTrue(output.contains("Customer: Bob Smith"));
        assertTrue(output.contains("E-mail: bob@example.com"));
        assertTrue(output.contains("2. Change customer"));
        assertTrue(output.contains("Please enter one of the available options."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "1\n0\n0\n",
            "1\nBob Smith\n 0 \n0\n",
            "1\nBob Smith\nbob@example.com\n0\n0\n",
            "1\nBob Smith\nbob@example.com\nKadıköy\n0\n0\n"
    })
    void registrationCanBeCancelledAtEveryFieldWithoutSubmitting(String script)
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        String output = run(script, customers);

        assertEquals(0, customers.registrationCalls);
        assertFalse(output.contains("Customer: "));
        assertEquals(2, occurrences(output, "1. Register a new customer"));
        assertEquals(1, occurrences(output, "Goodbye."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "1\n", "1\nBob Smith\n", "1\nBob Smith\nbob@example.com\n",
            "1\nBob Smith\nbob@example.com\nKadıköy\n", "2\n"
    })
    void endOfInputBeforeSubmittingAnyFormExitsWithoutPartialChanges(String script)
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        String output = run(script, customers);

        assertEquals(0, customers.registrationCalls);
        assertEquals(1, occurrences(output, "Goodbye."));
    }

    @Test
    void endOfInputAtCustomerMenuExitsNormally()
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        String output = run("1\nBob Smith\nbob@example.com\nKadıköy\nModa Street\n", customers);

        assertEquals(1, customers.registrationCalls);
        assertTrue(output.contains("Customer: Bob Smith"));
        assertEquals(1, occurrences(output, "Goodbye."));
    }

    @Test
    void loginCanBeCancelledWithoutLookingUpCustomer()
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        String output = run("2\n 0 \n0\n", customers);

        assertEquals(0, customers.loginCalls);
        assertEquals(2, occurrences(output, "1. Register a new customer"));
        assertTrue(output.contains("Enter 0 to go back."));
    }

    @ParameterizedTest
    @MethodSource("validationErrors")
    void expectedRegistrationErrorsReturnToWelcomeMenu(RuntimeException error)
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        customers.registrationFailure = error;
        String output = run("1\nBob Smith\nbob@example.com\nKadıköy\nModa Street\n0\n", customers);

        assertTrue(output.contains("Error: " + error.getMessage()));
        assertEquals(2, occurrences(output, "1. Register a new customer"));
        assertFalse(output.contains("Customer: "));
    }

    @Test
    void failedLoginReturnsToWelcomeAndAllowsRetryWithAnotherEmail()
    {
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
        customers.save(new Customer("Bob Smith", "bob@example.com", new Address("Kadıköy", "Moda Street")));

        String output = run("2\ninvalid\n2\nmissing@example.com\n2\nbob@example.com\n0\n", customers);

        assertEquals(2, occurrences(output, "Error: "));
        assertTrue(output.contains("Customer: Bob Smith"));
        assertTrue(output.contains("E-mail: bob@example.com"));
    }

    @Test
    void invalidRegistrationEmailReturnsToWelcomeBeforeAskingForAddress()
    {
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);

        String output = run("1\nCihangir\ncihangir\n0\n", customers);

        assertTrue(output.contains("Error: E-mail is not in the correct format: cihangir"));
        assertFalse(output.contains("District: "));
        assertFalse(output.contains("Street: "));
        assertEquals(2, occurrences(output, "1. Register a new customer"));
        assertFalse(customers.findByEmail("cihangir").isPresent());
        assertFalse(output.contains("Customer: "));
        assertEquals(1, occurrences(output, "Goodbye."));
    }

    @Test
    void earlyEmailErrorAllowsStartingAValidRegistration()
    {
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);

        String output = run("1\nCihangir\ncihangir\n"
                + "1\nCihangir\ncihangir@example.com\nKadıköy\nModa Street\n0\n", customers);

        assertEquals(1, occurrences(output, "Error: "));
        assertEquals(1, occurrences(output, "District: "));
        assertEquals(1, occurrences(output, "Street: "));
        assertTrue(output.indexOf("Error: ") < output.indexOf("District: "));
        assertTrue(output.contains("Customer: Cihangir"));
        assertTrue(output.contains("E-mail: cihangir@example.com"));
    }

    @Test
    void registerChangeCustomerAndLoginKeepRegisteredCustomersInMemory()
    {
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);

        String output = run("1\nBob Smith\nbob@example.com\nKadıköy\nModa Street\n2\n2\nBOB@EXAMPLE.COM\n0\n", customers);

        assertEquals(2, occurrences(output, "Customer: Bob Smith"));
        assertEquals(2, occurrences(output, "1. Register a new customer"));
        assertTrue(customers.findByEmail("bob@example.com").isPresent());
        assertTrue(output.contains("E-mail: bob@example.com"));
        assertFalse(output.contains("Error: "));
    }

    @Test
    void duplicateRegistrationDoesNotPreventLoggingIntoTheOriginalCustomer()
    {
        SqliteCustomerRepository customers = new SqliteCustomerRepository(database);
        String output = run("1\nBob Smith\nbob@example.com\nKadıköy\nModa Street\n2\n"
                + "1\nOther Customer\nBOB@EXAMPLE.COM\n"
                + "2\nbob@example.com\n0\n", customers);

        assertTrue(output.contains("Error: "));
        assertEquals(1, occurrences(output, "District: "));
        assertEquals(1, occurrences(output, "Street: "));
        assertFalse(output.contains("Please enter one of the available options."));
        assertEquals(2, occurrences(output, "Customer: Bob Smith"));
        assertFalse(output.contains("Customer: Other Customer"));
    }

    @Test
    void unexpectedRepositoryFailuresAreNotConvertedToValidationMessages()
    {
        RecordingCustomers customers = new RecordingCustomers(database);
        UnsupportedOperationException failure = new UnsupportedOperationException("Unexpected failure");
        customers.registrationFailure = failure;

        assertSame(failure, assertThrows(UnsupportedOperationException.class,
                () -> run("1\nBob Smith\nbob@example.com\nKadıköy\nModa Street\n", customers)));
    }

    private static Stream<RuntimeException> validationErrors()
    {
        return Stream.of(new IllegalArgumentException("Invalid registration."),
                new IllegalStateException("E-mail is already registered."));
    }

    private String run(String script, SqliteCustomerRepository customers)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Scanner scanner = new Scanner(script);
             PrintStream output = new PrintStream(bytes, true, StandardCharsets.UTF_8))
        {
            var restaurants = new TestRestaurantRepository();
            Customer.setRepositories(customers, restaurants,
                    new SqliteOrderRepository(database, customers, restaurants), new JsonDistrictRepository());
            try (AuditLogger logger = new AuditLogger(logs.resolve("foodflow.log"), CLOCK))
            {
                new ConsoleUI(new ConsoleInput(scanner, output), output, CLOCK, logger).run();
            }
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    private static int occurrences(String text, String part)
    {
        return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }

    private static final class RecordingCustomers extends SqliteCustomerRepository
    {
        private Customer registration;
        private RuntimeException registrationFailure;
        private int registrationCalls;
        private int loginCalls;

        private RecordingCustomers(DatabaseManager database)
        {
            super(database);
        }

        @Override
        public void save(Customer customer)
        {
            registrationCalls++;
            if (registrationFailure != null) throw registrationFailure;
            registration = customer;
            super.save(customer);
        }

        @Override
        public Optional<Customer> findByEmail(String email)
        {
            loginCalls++;
            return super.findByEmail(email);
        }
    }
}
