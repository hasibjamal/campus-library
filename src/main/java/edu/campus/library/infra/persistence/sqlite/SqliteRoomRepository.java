package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.room.Room;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class SqliteRoomRepository extends JdbcRepository<Room> {

    public SqliteRoomRepository(SqliteDatabase db) {
        super(db);
    }

    @Override
    protected String table() {
        return "rooms";
    }

    @Override
    protected List<String> columns() {
        return List.of("id", "name", "capacity", "staff_only");
    }

    @Override
    protected void bind(PreparedStatement st, Room r) throws SQLException {
        st.setString(1, r.id());
        st.setString(2, r.name());
        st.setInt(3, r.capacity());
        st.setInt(4, r.staffOnly() ? 1 : 0);
    }

    @Override
    protected Room map(ResultSet rs) throws SQLException {
        return new Room(rs.getString("id"), rs.getString("name"), rs.getInt("capacity"), rs.getInt("staff_only") == 1);
    }
}
