package edu.marmara.cse3063.foodflow;

import edu.marmara.cse3063.foodflow.infrastructure.repositories.InMemoryCustomerRepository;
import edu.marmara.cse3063.foodflow.infrastructure.repositories.InMemoryOrderRepository;
import edu.marmara.cse3063.foodflow.infrastructure.repositories.RestaurantRepository;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.ui.ConsoleInput;
import edu.marmara.cse3063.foodflow.ui.ConsoleUI;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Scanner;

/**
 * FoodFlow entry point.
 *
 * Keep this class tiny: it should only create the objects of your system,
 * connect them, and start the console user interface. No business rules here.
 */

public class App {

    public static void main(String[] args) {
        try (Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {
            var restaurants = new RestaurantRepository();
            Customer.setRepositories(new InMemoryCustomerRepository(), restaurants,
                    new InMemoryOrderRepository(), district -> Optional.empty());
            Restaurant.setRepository(restaurants);
            var input = new ConsoleInput(scanner, System.out);
            new ConsoleUI(input, System.out).run();
        } catch (IOException exception) {
            System.err.println("Error: Could not load restaurant data: " + exception.getMessage());
        }
    }
}
