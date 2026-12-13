package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.*;
import edu.marmara.cse3063.foodflow.domain.repositories.ICustomerRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Persists orders and their line-item snapshots in SQLite.
 *
 * <p>GRASP Pure Fabrication places SQL and transaction management in this
 * repository. SOLID's Dependency Inversion Principle guides the use of
 * customer and restaurant repository interfaces when restoring an order.
 */
public class SqliteOrderRepository implements IOrderRepository
{
    private static final String ORDER_SELECT = """
            SELECT o.order_number, o.customer_email, o.restaurant_id, o.status,
                   o.payment_method, o.delivery_district, o.delivery_street, o.delivery_fee,
                   o.placed_at, o.accepted_at, o.preperation_minutes, o.courier_id,
                   o.rejection_reason, l.item_name, l.unit_price, l.quantity
            FROM orders o
            LEFT JOIN order_lines l ON l.order_number = o.order_number
            """;

    private final DatabaseManager database;
    private final ICustomerRepository customers;
    private final IRestaurantRepository restaurants;

    /**
     * Creates a repository with the dependencies needed to restore orders.
     *
     * @param database the connection provider for order operations
     * @param customers the repository used to resolve saved customer emails
     * @param restaurants the repository used to resolve saved restaurant IDs
     */
    public SqliteOrderRepository(DatabaseManager database, ICustomerRepository customers, IRestaurantRepository restaurants)
    {
        if (database == null || customers == null || restaurants == null)
        {
            throw new IllegalArgumentException("Database, customers and restaurants are required.");
        }
        this.database = database;
        this.customers = customers;
        this.restaurants = restaurants;
    }

    /**
     * Saves a new order and its lines in one transaction or updates an existing order.
     * A new order receives its generated number after the transaction commits.
     * A saved cancellation is final, and a new cancellation requires a placed order.
     *
     * @param order the order to persist
     * @throws IllegalStateException if the order cannot be saved in its requested state or the write fails
     */
    @Override
    public synchronized void save(Order order)
    {
        int number = Math.toIntExact(order.getOrderNumber());
        if (number == 0 && order.getStatus() != OrderStatus.PLACED)
        {
            throw new IllegalStateException("Only a placed order can be saved as new.");
        }

        try (var connection = database.openConnection())
        {
            connection.setAutoCommit(false);
            try
            {
                if (number == 0)
                {
                    number = insertOrder(connection, order);
                    insertLines(connection, number, order.getLines());
                }
                else
                {
                    updateOrder(connection, number, order);
                }
                connection.commit();
            }
            catch (SQLException | RuntimeException failure)
            {
                try
                {
                    connection.rollback();
                }
                catch (SQLException rollbackFailure)
                {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }

            order.recordSave(number);
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not save order.", exception);
        }
    }

    private int insertOrder(Connection connection, Order order) throws SQLException
    {
        String sql = """
                     INSERT INTO orders (customer_email, restaurant_id, courier_id, status, payment_method,
                                         delivery_district, delivery_street, delivery_fee, preperation_minutes,
                                         placed_at, accepted_at, rejection_reason)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                     RETURNING order_number
                     """;
        try (var statement = connection.prepareStatement(sql))
        {
            statement.setString(1, order.getCustomer().getEmail());
            statement.setString(2, order.getRestaurant().getId());
            statement.setString(3, order.getCourierId());
            statement.setString(4, order.getStatus().name());
            statement.setString(5, order.getPaymentMethod().name());
            statement.setString(6, order.getDeliveryAddress().district());
            statement.setString(7, order.getDeliveryAddress().street());
            statement.setDouble(8, order.getDeliveryFee());
            statement.setInt(9, order.getPreparationMinutes());
            statement.setString(10, order.getPlacedAt().toString());
            LocalDateTime acceptedAt = order.getAcceptedAt();
            statement.setString(11, acceptedAt == null ? null : acceptedAt.toString());
            statement.setString(12, order.getRejectionReason());
            try (var rows = statement.executeQuery())
            {
                if (!rows.next())
                {
                    throw new SQLException("SQLite did not return an order number.");
                }
                int number = Math.toIntExact(rows.getLong("order_number"));
                if (number < 1)
                {
                    throw new SQLException("SQLite returned an invalid order number.");
                }
                return number;
            }
        }
    }

    private void insertLines(Connection connection, int number, List<OrderLine> lines) throws SQLException
    {
        String sql = """
                     INSERT INTO order_lines (order_number, line_number, item_name, unit_price, quantity)
                     VALUES (?, ?, ?, ?, ?)
                     """;
        try (var statement = connection.prepareStatement(sql))
        {
            int lineNumber = 1;
            for (OrderLine line : lines)
            {
                statement.setInt(1, number);
                statement.setInt(2, lineNumber++);
                statement.setString(3, line.getItemName());
                statement.setDouble(4, line.getUnitPrice());
                statement.setInt(5, line.getQuantity());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void updateOrder(Connection connection, int number, Order order) throws SQLException
    {
        String sql = """
                     UPDATE orders
                     SET status = ?, courier_id = ?, preperation_minutes = ?, accepted_at = ?, rejection_reason = ?
                     WHERE order_number = ?
                       AND CASE WHEN ? = 'CANCELLED' THEN status IN ('PLACED', 'CANCELLED')
                                ELSE status <> 'CANCELLED'
                           END
                     """;
        try (var statement = connection.prepareStatement(sql))
        {
            String status = order.getStatus().name();
            statement.setString(1, status);
            statement.setString(2, order.getCourierId());
            statement.setInt(3, order.getPreparationMinutes());
            LocalDateTime acceptedAt = order.getAcceptedAt();
            statement.setString(4, acceptedAt == null ? null : acceptedAt.toString());
            statement.setString(5, order.getRejectionReason());
            statement.setInt(6, number);
            statement.setString(7, status);
            if (statement.executeUpdate() != 1)
            {
                throw new IllegalStateException("Order " + number + " is missing or its saved status prevents this update.");
            }
        }
    }

    /**
     * Finds a saved order by its number, including its line items.
     *
     * @param orderId the order number
     * @return the saved order, or an empty result if the number is unknown
     * @throws IllegalStateException if the query fails or a saved reference is missing
     */
    @Override
    public Optional<Order> findById(int orderId)
    {
        String sql = ORDER_SELECT + """
                WHERE o.order_number = ?
                ORDER BY l.line_number
                """;

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql))
        {
            statement.setInt(1, orderId);
            try (var rows = statement.executeQuery())
            {
                return readOrders(rows).stream().findFirst();
            }
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not read order " + orderId + ".", exception);
        }
    }

    /**
     * Restores all saved orders and their line items.
     *
     * @return the orders in ascending order number
     * @throws IllegalStateException if the query fails or a saved order cannot be restored
     */
    public List<Order> loadAll()
    {
        String sql = ORDER_SELECT + "ORDER BY o.order_number, l.line_number";

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery())
        {
            return readOrders(rows);
        }
        catch (SQLException | RuntimeException exception)
        {
            throw new IllegalStateException("Could not load saved orders: " + exception.getMessage(), exception);
        }
    }

    private List<Order> readOrders(ResultSet rows) throws SQLException
    {
        List<Order> orders = new ArrayList<>();
        boolean hasRow = rows.next();
        while (hasRow)
        {
            hasRow = readOrder(rows, orders);
        }
        return orders;
    }

    // Leaves the cursor on the first row of the next order, or past the end.
    private boolean readOrder(ResultSet rows, List<Order> orders) throws SQLException
    {
        long number = rows.getLong("order_number");
        Customer customer = customers.findByEmail(rows.getString("customer_email"))
                .orElseThrow(() -> new IllegalStateException("No customer found for order " + number + "."));
        Restaurant restaurant = restaurants.findById(rows.getString("restaurant_id"))
                .orElseThrow(() -> new IllegalStateException("No restaurant found for order " + number + "."));
        Address deliveryAddress = new Address(rows.getString("delivery_district"), rows.getString("delivery_street"));
        PaymentMethod paymentMethod = PaymentMethod.valueOf(rows.getString("payment_method"));
        OrderStatus status = OrderStatus.valueOf(rows.getString("status"));
        double deliveryFee = rows.getDouble("delivery_fee");
        LocalDateTime placedAt = LocalDateTime.parse(rows.getString("placed_at"));
        String acceptedAtText = rows.getString("accepted_at");
        LocalDateTime acceptedAt = acceptedAtText == null ? null : LocalDateTime.parse(acceptedAtText);
        int preparationMinutes = rows.getInt("preperation_minutes");
        String courierId = rows.getString("courier_id");
        String rejectionReason = rows.getString("rejection_reason");

        ArrayList<OrderLine> lines = new ArrayList<>();
        boolean hasRow;
        do
        {
            String itemName = rows.getString("item_name");
            if (itemName == null)
            {
                throw new IllegalStateException("No lines found for order " + number + ".");
            }
            lines.add(new OrderLine(itemName, rows.getDouble("unit_price"), rows.getInt("quantity")));
            hasRow = rows.next();
        }
        while (hasRow && rows.getLong("order_number") == number);

        orders.add(new Order(number, customer, restaurant, deliveryAddress, lines, paymentMethod, deliveryFee,
                status, placedAt, acceptedAt, preparationMinutes, courierId, rejectionReason));
        return hasRow;
    }

    /**
     * Loads orders placed with the given restaurant.
     *
     * @param restaurantId the restaurant ID, with surrounding whitespace ignored
     * @return matching orders in ascending order number
     * @throws IllegalStateException if the query fails or a saved reference is missing
     */
    @Override
    public List<Order> findByRestaurantId(String restaurantId)
    {
        String sql = ORDER_SELECT + """
                WHERE o.restaurant_id = ?
                ORDER BY o.order_number, l.line_number
                """;

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql))
        {
            statement.setString(1, restaurantId.strip());
            try (var rows = statement.executeQuery())
            {
                return readOrders(rows);
            }
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not read orders for restaurant " + restaurantId + ".", exception);
        }
    }

    /**
     * Loads orders placed by the customer with the given email.
     *
     * @param email the customer email, ignoring case and surrounding spaces
     * @return matching orders in ascending order number
     * @throws IllegalStateException if the query fails or a saved reference is missing
     */
    @Override
    public List<Order> findByCustomerEmail(String email)
    {
        if (email == null)
        {
            throw new IllegalArgumentException("Email cannot be null.");
        }
        String customerEmail = email.trim();
        String sql = ORDER_SELECT + """
                WHERE o.customer_email = ?
                ORDER BY o.order_number, l.line_number
                """;

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql))
        {
            statement.setString(1, customerEmail);
            try (var rows = statement.executeQuery())
            {
                return readOrders(rows);
            }
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not read customer orders.", exception);
        }
    }

    /**
     * Loads accepted or ready orders awaiting courier assignment.
     *
     * @return unassigned orders sorted by acceptance time and then order number
     * @throws IllegalStateException if the query fails or a saved reference is missing
     */
    @Override
    public List<Order> findWaitingOrders()
    {
        String sql = ORDER_SELECT + """
                WHERE o.courier_id IS NULL AND o.status IN ('ACCEPTED', 'READY')
                ORDER BY o.accepted_at, o.order_number, l.line_number
                """;

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery())
        {
            return readOrders(rows);
        }
        catch (SQLException exception)
        {
            throw new IllegalStateException("Could not read orders waiting for a courier.", exception);
        }
    }

    /** Saves delivery, any reassignment and the courier as one SQLite transaction. */
    @Override
    public synchronized void saveDispatch(Courier courier, List<Order> changes)
    {
        try (var connection = database.openConnection())
        {
            connection.setAutoCommit(false);
            try
            {
                for (Order order : changes)
                {
                    updateOrder(connection, Math.toIntExact(order.getOrderNumber()), order);
                }
                SqliteCourierRepository.writeCourier(connection, courier);
                connection.commit();
            }
            catch (SQLException | RuntimeException failure)
            {
                try
                {
                    connection.rollback();
                }
                catch (SQLException rollbackFailure)
                {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
            for (Order order : changes)
            {
                order.recordSave(Math.toIntExact(order.getOrderNumber()));
            }
        }
        catch (SQLException failure)
        {
            throw new IllegalStateException("Could not save courier assignment.", failure);
        }
    }
}
