package edu.marmara.cse3063.foodflow.dal;

import edu.marmara.cse3063.foodflow.domain.models.Courier;
import edu.marmara.cse3063.foodflow.domain.repositories.ICourierRepository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads and writes courier records and their assignment state in SQLite.
 *
 * <p>As a GRASP Pure Fabrication, this repository translates between database
 * rows and couriers behind the domain's {@link ICourierRepository} contract.
 */
public class SqliteCourierRepository implements ICourierRepository {
    private static final String SELECT_COURIERS = """
            SELECT id, name, district, pin, online, active_order_id
            FROM couriers
            """;

    private final DatabaseManager database;

    /** Creates a repository using the default database configuration. */
    public SqliteCourierRepository() {
        this(new DatabaseManager());
    }

    /**
     * Creates a repository backed by the supplied database.
     *
     * @param database the connection provider for courier operations
     */
    public SqliteCourierRepository(DatabaseManager database) {
        this.database = database;
    }

    /**
     * Looks up a courier by its exact ID.
     *
     * @param id the courier ID
     * @return the matching courier, or an empty result if the ID is null or unknown
     * @throws IllegalStateException if the query fails
     */
    @Override
    public Optional<Courier> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }

        String sql = SELECT_COURIERS + "WHERE id = ?";

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(readCourier(rows)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not read courier " + id + ".", exception);
        }
    }

    /**
     * Loads all saved couriers.
     *
     * @return the couriers ordered by ID
     * @throws IllegalStateException if the query fails
     */
    @Override
    public List<Courier> findAll() {
        String sql = SELECT_COURIERS + "ORDER BY id";
        List<Courier> couriers = new ArrayList<>();

        try (var connection = database.openConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                couriers.add(readCourier(rows));
            }
            return couriers;
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not read couriers.", exception);
        }
    }

    private Courier readCourier(ResultSet rows) throws SQLException {
        long orderNumber = rows.getLong("active_order_id");
        Integer activeOrderId = rows.wasNull() ? null : Math.toIntExact(orderNumber);
        return new Courier(
                rows.getString("id"),
                rows.getString("name"),
                rows.getString("district"),
                rows.getString("pin"),
                rows.getBoolean("online"),
                activeOrderId);
    }

    /**
     * Inserts or updates a courier by ID, including its current district and assignment.
     *
     * @param courier the courier state to persist
     * @throws IllegalStateException if the write fails
     */
    @Override
    public void save(Courier courier) {
        try (var connection = database.openConnection()) {
            writeCourier(connection, courier);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not save courier " + courier.getId() + ".", exception);
        }
    }

    static void writeCourier(Connection connection, Courier courier) throws SQLException {
        String sql = """
                INSERT INTO couriers (id, name, district, pin, online, active_order_id)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    district = excluded.district,
                    pin = excluded.pin,
                    online = excluded.online,
                    active_order_id = excluded.active_order_id
                """;

        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, courier.getId());
            statement.setString(2, courier.getName());
            statement.setString(3, courier.getDistrict());
            statement.setString(4, courier.getPin());
            statement.setInt(5, courier.isOnline() ? 1 : 0);

            Integer activeOrderId = courier.getActiveOrderId().orElse(null);
            if (activeOrderId == null) {
                statement.setNull(6, Types.INTEGER);
            } else {
                statement.setInt(6, activeOrderId);
            }

            statement.executeUpdate();
        }
    }
}
