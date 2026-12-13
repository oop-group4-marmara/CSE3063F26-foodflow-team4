package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Customer;

import java.util.Optional;

/** Stores and finds customers (DIP: the domain owns it, the DAL implements it). */
public interface ICustomerRepository
{
    /** Saves a customer. */
    void save(Customer customer);
    /** Finds a customer by e-mail, or returns empty. */
    Optional<Customer> findByEmail(String email);
}
