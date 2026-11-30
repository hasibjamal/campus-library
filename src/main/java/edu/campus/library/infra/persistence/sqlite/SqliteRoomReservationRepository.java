package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.room.RoomReservation;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class SqliteRoomReservationRepository extends JdbcRepository<RoomReservation> {

    public SqliteRoomReservationRepository(SqliteDatabase db) {
        super(db);
    }

    @Override
    protected String table() {
        return "room_reservations";
    }

    @Override
    protected List<String> columns() {
        return List.of("id", "room_id", "member_id", "date", "start_hour", "end_hour", "purpose");
    }

    @Override
    protected void bind(PreparedStatement st, RoomReservation r) throws SQLException {
        st.setString(1, r.id());
        st.setString(2, r.roomId());
        st.setString(3, r.memberId());
        st.setString(4, text(r.date()));
        st.setInt(5, r.startHour());
        st.setInt(6, r.endHour());
        st.setString(7, r.purpose());
    }

    @Override
    protected RoomReservation map(ResultSet rs) throws SQLException {
        return RoomReservation.builder()
                .id(rs.getString("id"))
                .room(rs.getString("room_id"))
                .bookedBy(rs.getString("member_id"))
                .on(date(rs, "date"))
                .from(rs.getInt("start_hour"))
                .to(rs.getInt("end_hour"))
                .purpose(rs.getString("purpose"))
                .build();
    }
}
