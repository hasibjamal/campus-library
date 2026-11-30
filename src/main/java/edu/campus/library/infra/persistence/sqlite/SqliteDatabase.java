package edu.campus.library.infra.persistence.sqlite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** One SQLite database file. Creates the tables on first use. */
public final class SqliteDatabase {
    private static final String[] SCHEMA = {
        "CREATE TABLE IF NOT EXISTS members (id TEXT PRIMARY KEY, name TEXT NOT NULL, email TEXT NOT NULL,"
            + " type TEXT NOT NULL, active INTEGER NOT NULL, fine_balance TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS loans (id TEXT PRIMARY KEY, book_id TEXT NOT NULL, member_id TEXT NOT NULL,"
            + " created_on TEXT NOT NULL, borrowed_on TEXT, due_date TEXT, returned_on TEXT, fine TEXT NOT NULL,"
            + " state TEXT NOT NULL, renewals INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS rooms (id TEXT PRIMARY KEY, name TEXT NOT NULL, capacity INTEGER NOT NULL,"
            + " staff_only INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS room_reservations (id TEXT PRIMARY KEY, room_id TEXT NOT NULL,"
            + " member_id TEXT NOT NULL, date TEXT NOT NULL, start_hour INTEGER NOT NULL,"
            + " end_hour INTEGER NOT NULL, purpose TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS sections (id INTEGER PRIMARY KEY, parent_id INTEGER, name TEXT NOT NULL,"
            + " position INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS books (id TEXT PRIMARY KEY, section_id INTEGER NOT NULL, title TEXT NOT NULL,"
            + " author TEXT NOT NULL, year INTEGER NOT NULL, position INTEGER NOT NULL)"
    };

    private final String url;

    public SqliteDatabase(Path file) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (java.io.IOException e) {
            throw new DataAccessException("Cannot create folder for " + file, e);
        }
        this.url = "jdbc:sqlite:" + file.toAbsolutePath();
        try (Connection c = connect(); Statement st = c.createStatement()) {
            for (String sql : SCHEMA) {
                st.execute(sql);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Cannot create schema in " + file, e);
        }
    }

    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url);
    }
}
