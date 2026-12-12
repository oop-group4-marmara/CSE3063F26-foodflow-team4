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
import edu.marmara.cse3063.foodflow.ui.AuditLogger;
import edu.marmara.cse3063.foodflow.ui.ConsoleInput;
import edu.marmara.cse3063.foodflow.ui.ConsoleUI;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Scanner;

/**
 * FoodFlow entry point.
 *
 * Keep this class tiny: it should only create the objects of your system,
 * connect them, and start the console user interface. No business rules here.
 */

public class App {

    private static final String TIME_OPTION = "--time=";

    public static void main(String[] args) {
        Clock clock;
        try {
            clock = parseClock(args);
        } catch (IllegalArgumentException exception) {
            System.err.println("Error: " + exception.getMessage() + " FoodFlow did not start.");
            return;
        }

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
            var courierRepository = new SqliteCourierRepository(database);
            Restaurant.setRepositories(restaurantRepository, orderRepository, courierRepository, districtRepository);
            Courier.setRepositories(courierRepository, orderRepository, districtRepository);
        } catch (UncheckedIOException exception) {
            System.err.println("Error: Could not load reference data. FoodFlow did not start. "
                    + exception.getCause().getMessage());
            return;
        } catch (IllegalStateException exception) {
            System.err.println("Error: The saved state is damaged. FoodFlow did not start. "
                    + exception.getMessage());
            return;
        }

        try (AuditLogger logger = new AuditLogger(Path.of("logs", "foodflow.log"), clock);
             Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {
            var input = new ConsoleInput(scanner, System.out);
            new ConsoleUI(input, System.out, clock, logger).run();
        } catch (UncheckedIOException exception) {
            System.err.println("Error: Could not open the log file. FoodFlow did not start. "
                    + exception.getCause().getMessage());
        }
    }

    /**
     * Reads the clock from the command line: the system clock, or with {@code --time=2026-11-20T21:30}
     * a clock that starts at that moment and then runs normally.
     *
     * @param args the command-line arguments
     * @return the application clock
     * @throws IllegalArgumentException if the {@code --time} value is not a date and time
     */
    public static Clock parseClock(String[] args) {
        return parseClock(args, Clock.systemDefaultZone());
    }

    static Clock parseClock(String[] args, Clock systemClock) {
        for (String arg : args) {
            if (!arg.startsWith(TIME_OPTION)) {
                continue;
            }
            LocalDateTime start;
            try {
                start = LocalDateTime.parse(arg.substring(TIME_OPTION.length()));
            } catch (DateTimeParseException exception) {
                throw new IllegalArgumentException("--time must look like --time=2026-11-20T21:30.");
            }
            Duration offset = Duration.between(systemClock.instant(),
                    start.atZone(systemClock.getZone()).toInstant());
            return Clock.offset(systemClock, offset);
        }
        return systemClock;
    }
}
