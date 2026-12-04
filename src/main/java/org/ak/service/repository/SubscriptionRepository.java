package org.ak.service.repository;

import lombok.RequiredArgsConstructor;
import org.ak.service.exception.DataAccessException;
import org.ak.service.model.Boat;
import org.ak.service.model.CorporateBoatRental;
import org.ak.service.model.IndividualBoatRental;
import org.ak.service.model.Option;
import org.ak.service.model.PromoCode;
import org.ak.service.model.RentalType;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Слой доступа к данным (Repository). ВЕСЬ SQL и JDBC находятся только здесь.
 * Правила: только PreparedStatement (без конкатенации SQL) и try-with-resources
 * для Connection / PreparedStatement / ResultSet (нет утечек соединений).
 */
@RequiredArgsConstructor
public class SubscriptionRepository {

    private static final String SELECT_RENTALS =
            "SELECT email, phone, owner_name, rental_type, base_price, balance, corporate_discount "
                    + "FROM rentals";

    private final String jdbcUrl;
    private final String user;
    private final String password;

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, user, password);
    }

    /** Читает schema.sql из resources и выполняет его при старте программы. */
    public void initDatabase() {
        String script;
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("schema.sql")) {
            if (is == null) {
                throw new DataAccessException("Файл schema.sql не найден в папке resources");
            }
            script = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DataAccessException("Не удалось прочитать schema.sql", e);
        }
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            for (String query : script.split(";")) {
                if (!query.isBlank()) {
                    stmt.execute(query.trim());
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при инициализации базы данных", e);
        }
    }

    /** Сохраняет клиента, его опции и промокоды в ОДНОЙ транзакции. */
    public void save(String email, Boat boat) {
        String insertRental = "INSERT INTO rentals (email, phone, owner_name, rental_type, base_price, "
                + "balance, corporate_discount) VALUES (?, ?, ?, ?, ?, ?, ?)";
        String insertOption = "INSERT INTO rental_options (rental_email, option_name, option_price) VALUES (?, ?, ?)";
        String insertPromo = "INSERT INTO rental_promos (rental_email, promo_code, discount_percent, expires_at) "
                + "VALUES (?, ?, ?, ?)";

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement rentalStmt = conn.prepareStatement(insertRental);
                 PreparedStatement optionStmt = conn.prepareStatement(insertOption);
                 PreparedStatement promoStmt = conn.prepareStatement(insertPromo)) {

                double corporateDiscount = boat instanceof CorporateBoatRental corp
                        ? corp.getCorporateDiscount() : 0.0;

                rentalStmt.setString(1, email);
                rentalStmt.setString(2, boat.getPhone());
                rentalStmt.setString(3, boat.getOwnerName());
                rentalStmt.setString(4, boat.getRentalType().name());
                rentalStmt.setDouble(5, boat.getBasePrice());
                rentalStmt.setDouble(6, boat.getBalance());
                rentalStmt.setDouble(7, corporateDiscount);
                rentalStmt.executeUpdate();

                for (Option option : boat.getAppliedOptions()) {
                    optionStmt.setString(1, email);
                    optionStmt.setString(2, option.getName());
                    optionStmt.setDouble(3, option.getPrice());
                    optionStmt.addBatch();
                }
                optionStmt.executeBatch();

                for (PromoCode promo : boat.getAppliedPromos()) {
                    promoStmt.setString(1, email);
                    promoStmt.setString(2, promo.getCode());
                    promoStmt.setDouble(3, promo.getDiscountPercent());
                    promoStmt.setDate(4, Date.valueOf(promo.getExpiresAt()));
                    promoStmt.addBatch();
                }
                promoStmt.executeBatch();

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при сохранении клиента " + email, e);
        }
    }

    /** Ищет клиента по email; подгружает опции и промокоды из связанных таблиц. */
    public Optional<Boat> findByEmail(String email) {
        String sql = SELECT_RENTALS + " WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                List<Option> options = loadOptions(conn, email);
                List<PromoCode> promos = loadPromos(conn, email);
                return Optional.of(mapRow(rs, options, promos));
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при поиске клиента " + email, e);
        }
    }

    /** Возвращает всех клиентов (3 запроса, без «N+1») для аналитики Stream API. */
    public List<Boat> findAll() {
        String optionsSql = "SELECT rental_email, option_name, option_price FROM rental_options ORDER BY id";
        String promosSql = "SELECT rental_email, promo_code, discount_percent, expires_at "
                + "FROM rental_promos ORDER BY id";
        try (Connection conn = getConnection();
             PreparedStatement optStmt = conn.prepareStatement(optionsSql);
             PreparedStatement promoStmt = conn.prepareStatement(promosSql);
             PreparedStatement rentalStmt = conn.prepareStatement(SELECT_RENTALS + " ORDER BY email")) {

            Map<String, List<Option>> options = new HashMap<>();
            try (ResultSet rs = optStmt.executeQuery()) {
                while (rs.next()) {
                    options.computeIfAbsent(rs.getString("rental_email"), k -> new ArrayList<>())
                            .add(new Option(rs.getString("option_name"), rs.getDouble("option_price")));
                }
            }
            Map<String, List<PromoCode>> promos = new HashMap<>();
            try (ResultSet rs = promoStmt.executeQuery()) {
                while (rs.next()) {
                    promos.computeIfAbsent(rs.getString("rental_email"), k -> new ArrayList<>())
                            .add(readPromo(rs));
                }
            }
            List<Boat> result = new ArrayList<>();
            try (ResultSet rs = rentalStmt.executeQuery()) {
                while (rs.next()) {
                    String email = rs.getString("email");
                    result.add(mapRow(rs,
                            options.getOrDefault(email, List.of()),
                            promos.getOrDefault(email, List.of())));
                }
            }
            return result;
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при получении списка клиентов", e);
        }
    }

    /** Список email всех клиентов (для рассылок и массовой оплаты). */
    public List<String> findAllEmails() {
        String sql = "SELECT email FROM rentals ORDER BY email";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            List<String> emails = new ArrayList<>();
            while (rs.next()) {
                emails.add(rs.getString(1));
            }
            return emails;
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при получении списка email", e);
        }
    }

    public boolean existsByEmail(String email) {
        String sql = "SELECT 1 FROM rentals WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при проверке email " + email, e);
        }
    }

    public long count() {
        String sql = "SELECT COUNT(*) FROM rentals";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при подсчёте клиентов", e);
        }
    }

    /** Сохраняет новый баланс после списания. @return true, если клиент найден. */
    public boolean updateBalance(String email, double newBalance) {
        String sql = "UPDATE rentals SET balance = ? WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setDouble(1, newBalance);
            stmt.setString(2, email);
            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при обновлении баланса " + email, e);
        }
    }

    /** Удаляет клиента; опции и промокоды удаляются каскадом (ON DELETE CASCADE). */
    public boolean deleteByEmail(String email) {
        String sql = "DELETE FROM rentals WHERE email = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            return stmt.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Ошибка при удалении клиента " + email, e);
        }
    }

    // ---------- вспомогательные методы ----------

    private List<Option> loadOptions(Connection conn, String email) throws SQLException {
        String sql = "SELECT option_name, option_price FROM rental_options WHERE rental_email = ? ORDER BY id";
        List<Option> options = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    options.add(new Option(rs.getString("option_name"), rs.getDouble("option_price")));
                }
            }
        }
        return options;
    }

    private List<PromoCode> loadPromos(Connection conn, String email) throws SQLException {
        String sql = "SELECT promo_code, discount_percent, expires_at FROM rental_promos "
                + "WHERE rental_email = ? ORDER BY id";
        List<PromoCode> promos = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, email);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    promos.add(readPromo(rs));
                }
            }
        }
        return promos;
    }

    private PromoCode readPromo(ResultSet rs) throws SQLException {
        return new PromoCode(rs.getString("promo_code"), rs.getDouble("discount_percent"),
                rs.getDate("expires_at").toLocalDate());
    }

    /** Восстанавливает нужный класс-наследник по колонке rental_type. */
    private Boat mapRow(ResultSet rs, List<Option> options, List<PromoCode> promos) throws SQLException {
        RentalType type = RentalType.valueOf(rs.getString("rental_type"));
        String ownerName = rs.getString("owner_name");
        String phone = rs.getString("phone");
        double basePrice = rs.getDouble("base_price");
        double balance = rs.getDouble("balance");

        return switch (type) {
            case CORPORATE -> new CorporateBoatRental(ownerName, phone, basePrice, balance,
                    rs.getDouble("corporate_discount"), options, promos);
            case INDIVIDUAL -> new IndividualBoatRental(ownerName, phone, basePrice, balance,
                    options, promos);
        };
    }
}
