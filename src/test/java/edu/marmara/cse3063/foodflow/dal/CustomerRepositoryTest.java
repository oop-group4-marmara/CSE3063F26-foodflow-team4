package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomerRepositoryTest
{
    @Test
    @ResourceLock("java.util.Locale")
    void emailLookupIsIndependentOfTurkishLocale(@TempDir Path directory)
    {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            SqliteCustomerRepository repository = new SqliteCustomerRepository(TestDatabase.create(directory));
            Customer customer = new Customer("Alice", "alice@example.com", new Address("District", "Street"));
            repository.save(customer);

            Customer saved = repository.findByEmail("alice@example.com").orElseThrow();
            assertEquals(customer.getName(), saved.getName());
            assertEquals(customer.getEmail(), saved.getEmail());
            assertEquals(customer.getAddress(), saved.getAddress());
            assertTrue(repository.findByEmail(" alice@example.com ").isPresent());
            assertTrue(repository.findByEmail("ALICE@EXAMPLE.COM").isPresent());
        } finally {
            Locale.setDefault(original);
        }
    }
}
