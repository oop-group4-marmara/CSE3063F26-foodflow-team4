package edu.marmara.cse3063.foodflow;

import edu.marmara.cse3063.foodflow.dal.DatabaseManager;
import edu.marmara.cse3063.foodflow.dal.JsonDistrictRepository;
import edu.marmara.cse3063.foodflow.dal.JsonReferenceDataLoader;
import edu.marmara.cse3063.foodflow.dal.SqliteCourierRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteCustomerRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteOrderRepository;
import edu.marmara.cse3063.foodflow.dal.SqliteRestaurantRepository;
import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.models.Restaurant;
import edu.marmara.cse3063.foodflow.ui.ConsoleInput;
import edu.marmara.cse3063.foodflow.ui.ConsoleUI;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Scanner;

/**
 * FoodFlow entry point.
 *
 * Keep this class tiny: it should only create the objects of your system,
 * connect them, and start the console user interface. No business rules here.
 */

public class App {

    public static void main(String[] args) {
        try {
            var loader = new JsonReferenceDataLoader(Path.of("data"));
            var restaurants = loader.loadRestaurants();
            var districts = loader.loadDistricts();
            var couriers = loader.loadCouriers();

            var database = new DatabaseManager();
            if (database.exists()) {
                database.checkIntegrity();
            } else {
                database.initializeSchema();
                database.seedReferenceData(restaurants, couriers);
            }

            var restaurantRepository = new SqliteRestaurantRepository(database, restaurants);
            restaurantRepository.loadMenuItems();
            var customerRepository = new SqliteCustomerRepository(database);
            var orderRepository = new SqliteOrderRepository(database, customerRepository, restaurantRepository);
            customerRepository.loadAll();
            orderRepository.loadAll();

            var districtRepository = new JsonDistrictRepository(districts);
            Customer.setRepositories(customerRepository, restaurantRepository, orderRepository, districtRepository);
            Restaurant.setRepository(restaurantRepository);
            Courier.setRepositories(new SqliteCourierRepository(database), orderRepository, districtRepository);
        } catch (UncheckedIOException exception) {
            System.err.println("Error: Could not load reference data. FoodFlow did not start. "
                    + exception.getCause().getMessage());
            return;
        } catch (IllegalStateException exception) {
            System.err.println("Error: The saved state is damaged. FoodFlow did not start. "
                    + exception.getMessage());
            return;
        }

        try (Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {
            var input = new ConsoleInput(scanner, System.out);
            new ConsoleUI(input, System.out).run();
        }
    }
}
