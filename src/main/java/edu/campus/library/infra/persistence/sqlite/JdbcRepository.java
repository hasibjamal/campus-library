package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.Identifiable;
import edu.campus.library.domain.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Third Repository implementation: rows in SQLite. The SQL for save/find/delete
 * is written once here (Template Method); each subclass only maps its columns.
 */
public abstract class JdbcRepository<T extends Identifiable> implements Repository<T> {
    private final SqliteDatabase db;

    protected JdbcRepository(SqliteDatabase db) {
        this.db = db;
    }

    /** Table name. */
    protected abstract String table();

    /** Column names; the first must be "id". */
    protected abstract List<String> columns();

    /** Puts the entity's values into the statement, in {@link #columns()} order, from index 1. */
    protected abstract void bind(PreparedStatement st, T entity) throws SQLException;

    /** Builds an entity from the current row. */
    protected abstract T map(ResultSet rs) throws SQLException;

    @Override
    public T save(T entity) {
        List<String> cols = columns();
        String placeholders = cols.stream().map(c -> "?").collect(Collectors.joining(", "));
        String updates = cols.stream().skip(1).map(c -> c + " = excluded." + c).collect(Collectors.joining(", "));
        String sql = "INSERT INTO " + table() + " (" + String.join(", ", cols) + ") VALUES (" + placeholders
                + ") ON CONFLICT(id) DO UPDATE SET " + updates;
        try (Connection c = db.connect(); PreparedStatement st = c.prepareStatement(sql)) {
            bind(st, entity);
            st.executeUpdate();
            return entity;
        } catch (SQLException e) {
            throw new DataAccessException("Cannot save " + entity.id() + " in " + table(), e);
        }
    }

    @Override
    public Optional<T> findById(String id) {
        String sql = "SELECT * FROM " + table() + " WHERE id = ?";
        try (Connection c = db.connect(); PreparedStatement st = c.prepareStatement(sql)) {
            st.setString(1, id);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Cannot read " + id + " from " + table(), e);
        }
    }

    @Override
    public List<T> findAll() {
        String sql = "SELECT * FROM " + table() + " ORDER BY rowid";
        try (Connection c = db.connect(); PreparedStatement st = c.prepareStatement(sql);
             ResultSet rs = st.executeQuery()) {
            List<T> all = new ArrayList<>();
            while (rs.next()) {
                all.add(map(rs));
            }
            return all;
        } catch (SQLException e) {
            throw new DataAccessException("Cannot read " + table(), e);
        }
    }

    @Override
    public void deleteById(String id) {
        String sql = "DELETE FROM " + table() + " WHERE id = ?";
        try (Connection c = db.connect(); PreparedStatement st = c.prepareStatement(sql)) {
            st.setString(1, id);
            st.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Cannot delete " + id + " from " + table(), e);
        }
    }

    // ----- small helpers for subclasses -----

    protected static String text(LocalDate d) {
        return d == null ? null : d.toString();
    }

    protected static LocalDate date(ResultSet rs, String column) throws SQLException {
        String v = rs.getString(column);
        return v == null ? null : LocalDate.parse(v);
    }

    protected static BigDecimal money(ResultSet rs, String column) throws SQLException {
        return new BigDecimal(rs.getString(column));
    }
}
