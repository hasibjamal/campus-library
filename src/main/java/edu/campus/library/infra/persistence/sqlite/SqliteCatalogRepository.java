package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.catalog.Book;
import edu.campus.library.domain.catalog.CatalogComponent;
import edu.campus.library.domain.catalog.CatalogRepository;
import edu.campus.library.domain.catalog.Section;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores the catalogue tree in two tables (sections with a parent id, books
 * with a section id). The tree is cached; every save rewrites both tables in
 * one transaction.
 */
public class SqliteCatalogRepository implements CatalogRepository {
    private final SqliteDatabase db;
    private Section root;

    public SqliteCatalogRepository(SqliteDatabase db) {
        this.db = db;
    }

    @Override
    public synchronized Section loadRoot() {
        if (root == null) {
            root = read();
        }
        return root;
    }

    @Override
    public synchronized void saveRoot(Section newRoot) {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.executeUpdate("DELETE FROM books");
                st.executeUpdate("DELETE FROM sections");
            }
            try (PreparedStatement sec = c.prepareStatement(
                         "INSERT INTO sections (id, parent_id, name, position) VALUES (?, ?, ?, ?)");
                 PreparedStatement book = c.prepareStatement(
                         "INSERT INTO books (id, section_id, title, author, year, position) VALUES (?, ?, ?, ?, ?, ?)")) {
                writeSection(newRoot, null, 0, new int[] {0}, sec, book);
            }
            c.commit();
            root = newRoot;
        } catch (SQLException e) {
            throw new DataAccessException("Cannot save catalogue", e);
        }
    }

    private void writeSection(Section s, Integer parentId, int position, int[] nextId,
                              PreparedStatement sec, PreparedStatement book) throws SQLException {
        int id = ++nextId[0];
        sec.setInt(1, id);
        if (parentId == null) {
            sec.setNull(2, java.sql.Types.INTEGER);
        } else {
            sec.setInt(2, parentId);
        }
        sec.setString(3, s.name());
        sec.setInt(4, position);
        sec.executeUpdate();
        int pos = 0;
        for (CatalogComponent child : s.children()) {
            if (child instanceof Section sub) {
                writeSection(sub, id, pos, nextId, sec, book);
            } else if (child instanceof Book b) {
                book.setString(1, b.id());
                book.setInt(2, id);
                book.setString(3, b.title());
                book.setString(4, b.author());
                book.setInt(5, b.year());
                book.setInt(6, pos);
                book.executeUpdate();
            }
            pos++;
        }
    }

    private record Node(int position, CatalogComponent component) {
    }

    private Section read() {
        try (Connection c = db.connect(); Statement st = c.createStatement()) {
            Map<Integer, Section> sections = new HashMap<>();
            Map<Integer, Integer> parents = new HashMap<>();
            Map<Integer, Integer> positions = new HashMap<>();
            Integer rootId = null;
            try (ResultSet rs = st.executeQuery("SELECT id, parent_id, name, position FROM sections")) {
                while (rs.next()) {
                    int id = rs.getInt("id");
                    sections.put(id, new Section(rs.getString("name")));
                    int parent = rs.getInt("parent_id");
                    if (rs.wasNull()) {
                        rootId = id;
                    } else {
                        parents.put(id, parent);
                    }
                    positions.put(id, rs.getInt("position"));
                }
            }
            if (rootId == null) {
                return new Section("Catalogue");
            }
            Map<Integer, List<Node>> children = new HashMap<>();
            parents.forEach((id, parent) ->
                    children.computeIfAbsent(parent, k -> new ArrayList<>()).add(new Node(positions.get(id), sections.get(id))));
            try (ResultSet rs = st.executeQuery("SELECT id, section_id, title, author, year, position FROM books")) {
                while (rs.next()) {
                    Book b = new Book(rs.getString("id"), rs.getString("title"), rs.getString("author"), rs.getInt("year"));
                    children.computeIfAbsent(rs.getInt("section_id"), k -> new ArrayList<>())
                            .add(new Node(rs.getInt("position"), b));
                }
            }
            children.forEach((sectionId, nodes) -> {
                nodes.sort((a, b) -> Integer.compare(a.position(), b.position()));
                Section s = sections.get(sectionId);
                if (s != null) {
                    nodes.forEach(n -> s.add(n.component()));
                }
            });
            return sections.get(rootId);
        } catch (SQLException e) {
            throw new DataAccessException("Cannot read catalogue", e);
        }
    }
}
