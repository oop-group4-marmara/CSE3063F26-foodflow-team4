package edu.marmara.cse3063.foodflow.infrastructure.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryCustomerRepositoryTest
{
    @Test
    @ResourceLock("java.util.Locale")
    void emailLookupIsIndependentOfTurkishLocale() throws Exception
    {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            InMemoryCustomerRepository repository = new InMemoryCustomerRepository();
            Customer customer = new Customer("Alice", " ALICE@EXAMPLE.COM ", new Address("District", "Street"));
            repository.save(customer);

            assertSame(customer, repository.findByEmail("alice@example.com").orElseThrow());
            assertTrue(repository.findByEmail(" alice@example.com ").isPresent());
            assertTrue(repository.findByEmail("ALICE@EXAMPLE.COM").isPresent());
        } finally {
            Locale.setDefault(original);
        }
    }
}
