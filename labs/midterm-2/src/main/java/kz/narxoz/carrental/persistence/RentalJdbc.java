package kz.narxoz.carrental.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kz.narxoz.carrental.domain.Rental;
import kz.narxoz.carrental.domain.RentalStatus;
import kz.narxoz.carrental.domain.RentalView;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RentalJdbc {

    private final JdbcTemplate jdbc;

    public RentalJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID id, String businessKey, RentalStatus status, String title) {
        jdbc.update(
                "INSERT INTO rental_request (id, business_key, status, title) VALUES (?, ?, ?, ?)",
                id, businessKey, status.name(), title);
    }

    public int count(String businessKey) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM rental_request WHERE business_key = ?", Integer.class, businessKey);
        return n == null ? 0 : n;
    }

    public Optional<RentalStatus> findStatus(String businessKey) {
        return jdbc.query(
                        "SELECT status FROM rental_request WHERE business_key = ?",
                        (rs, i) -> rs.getString("status"), businessKey)
                .stream()
                .findFirst()
                .map(RentalJdbc::toStatus);
    }

    public int updateStatus(String businessKey, RentalStatus status) {
        return jdbc.update(
                "UPDATE rental_request SET status = ? WHERE business_key = ?", status.name(), businessKey);
    }

    public Optional<Rental> findById(UUID id) {
        return jdbc.query(
                        "SELECT id, business_key, status, title FROM rental_request WHERE id = ?",
                        (rs, i) -> new Rental(
                                rs.getObject("id", UUID.class),
                                rs.getString("business_key"),
                                toStatus(rs.getString("status")),
                                rs.getString("title")),
                        id)
                .stream()
                .findFirst();
    }

    public Optional<Rental> findByBusinessKey(String businessKey) {
        return jdbc.query(
                        "SELECT id, business_key, status, title FROM rental_request WHERE business_key = ?",
                        (rs, i) -> new Rental(
                                rs.getObject("id", UUID.class),
                                rs.getString("business_key"),
                                toStatus(rs.getString("status")),
                                rs.getString("title")),
                        businessKey)
                .stream()
                .findFirst();
    }

    public int updateStatusById(UUID id, RentalStatus status) {
        return jdbc.update("UPDATE rental_request SET status = ? WHERE id = ?", status.name(), id);
    }

    public int updateStatusIfCurrent(UUID id, RentalStatus from, RentalStatus to) {
        return jdbc.update(
                "UPDATE rental_request SET status = ? WHERE id = ? AND status = ?",
                to.name(), id, from.name());
    }

    /** RR-1001, RR-1002, ... from a database sequence. */
    public String nextBusinessKey() {
        return jdbc.queryForObject("SELECT 'RR-' || nextval('rental_key_seq')", String.class);
    }

    /** All requests (customerId null) or only the ones of one customer, newest first. */
    public List<RentalView> findViews(UUID customerId) {
        String sql = VIEW_SQL + (customerId == null ? "" : " WHERE r.customer_id = ?") + " ORDER BY r.created_at DESC";
        return customerId == null
                ? jdbc.query(sql, RentalJdbc::toView)
                : jdbc.query(sql, RentalJdbc::toView, customerId);
    }

    public Optional<RentalView> findViewById(UUID id) {
        return jdbc.query(VIEW_SQL + " WHERE r.id = ?", RentalJdbc::toView, id).stream().findFirst();
    }

    private static final String VIEW_SQL =
            "SELECT r.id, r.business_key, r.status, r.title, r.created_at, u.username AS customer"
                    + " FROM rental_request r LEFT JOIN app_user u ON u.id = r.customer_id";

    private static RentalView toView(ResultSet rs, int row) throws SQLException {
        return new RentalView(
                rs.getObject("id", UUID.class),
                rs.getString("business_key"),
                toStatus(rs.getString("status")),
                rs.getString("title"),
                rs.getString("customer"),
                rs.getObject("created_at", OffsetDateTime.class));
    }

    private static RentalStatus toStatus(String text) {
        try {
            return RentalStatus.valueOf(text);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Unknown status in database: " + text, ex);
        }
    }
}
