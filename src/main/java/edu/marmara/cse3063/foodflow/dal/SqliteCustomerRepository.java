package edu.marmara.cse3063.foodflow.dal;
import edu.marmara.cse3063.foodflow.domain.models.Address;
import edu.marmara.cse3063.foodflow.domain.models.Customer;
import edu.marmara.cse3063.foodflow.domain.repositories.ICustomerRepository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;


/**
 * Stores customer identities and addresses in SQLite.
 *
 * <p>As a GRASP Pure Fabrication, this repository owns JDBC and row mapping
 * behind the domain's {@link ICustomerRepository} contract.
 *
 * <p>Liskov Substitution (LSP): a missing customer yields Optional.empty().
 */
public class SqliteCustomerRepository implements ICustomerRepository
{
    private static final String SELECT_CUSTOMERS = """
            SELECT email, name, district, street
            FROM customers
            """;

    private final DatabaseManager database;

    /** Creates a repository using the default database configuration. */
    public SqliteCustomerRepository() {
        this(new DatabaseManager());
    }

    /**
     * Creates a repository backed by the supplied database.
     *
     * @param database the connection provider for customer operations
     */
    public SqliteCustomerRepository(DatabaseManager database) {
        this.database = database;
    }

    /**
     * Finds a customer by email, ignoring case and surrounding spaces.
     *
     * @param email the email to look up
     * @return the matching customer, or an empty result if the email is null or unknown
     * @throws IllegalStateException if the query fails
     */
    @Override
    public Optional<Customer> findByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }

        String sql = SELECT_CUSTOMERS + "WHERE email = ?";

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, email.trim().toLowerCase(Locale.ROOT));

            try (var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(readCustomer(rows)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Customer query failed.", exception);
        }
    }

    /**
     * Loads all saved customers and their addresses.
     *
     * @return the customers read from SQLite
     * @throws IllegalStateException if the query fails or a row cannot be mapped
     */
    public List<Customer> loadAll() {
        List<Customer> customers = new ArrayList<>();
        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(SELECT_CUSTOMERS);
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                customers.add(readCustomer(rows));
            }
            return customers;
        } catch (SQLException | IllegalArgumentException exception) {
            throw new IllegalStateException("Could not load saved customers: " + exception.getMessage(), exception);
        }
    }

    private static Customer readCustomer(ResultSet rows) throws SQLException {
        return new Customer(
                rows.getString("name"),
                rows.getString("email"),
                new Address(rows.getString("district"), rows.getString("street"))
        );
    }

    /**
     * Inserts a new customer and address using the email as the primary key.
     *
     * @param customer the customer to insert, with null treated as a no-op
     * @throws IllegalStateException if the insert fails, including a duplicate email
     */
    @Override
    public void save(Customer customer) {
        if (customer == null) {
            return;
        }

        String sql = """
            INSERT INTO customers (email, name, district, street)
            VALUES (?, ?, ?, ?)
        """;

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, customer.getEmail());
            statement.setString(2, customer.getName());
            statement.setString(3, customer.getAddress().district());
            statement.setString(4, customer.getAddress().street());

            statement.executeUpdate();

        } catch (SQLException exception) {
            throw new IllegalStateException("Customer Insert query failed.", exception);
        }
    }
}
