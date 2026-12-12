package edu.marmara.cse3063.foodflow.domain.repositories;

import edu.marmara.cse3063.foodflow.domain.models.Customer;

import java.util.Optional;

public interface ICustomerRepository
{
    void save(Customer customer);
    Optional<Customer> findByEmail(String email);
}
