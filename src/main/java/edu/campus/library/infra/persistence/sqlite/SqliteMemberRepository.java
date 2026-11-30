package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.member.Member;
import edu.campus.library.domain.member.MemberType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class SqliteMemberRepository extends JdbcRepository<Member> {

    public SqliteMemberRepository(SqliteDatabase db) {
        super(db);
    }

    @Override
    protected String table() {
        return "members";
    }

    @Override
    protected List<String> columns() {
        return List.of("id", "name", "email", "type", "active", "fine_balance");
    }

    @Override
    protected void bind(PreparedStatement st, Member m) throws SQLException {
        st.setString(1, m.id());
        st.setString(2, m.name());
        st.setString(3, m.email());
        st.setString(4, m.type().name());
        st.setInt(5, m.isActive() ? 1 : 0);
        st.setString(6, m.fineBalance().toPlainString());
    }

    @Override
    protected Member map(ResultSet rs) throws SQLException {
        return Member.restore(rs.getString("id"), rs.getString("name"), rs.getString("email"),
                MemberType.valueOf(rs.getString("type")), rs.getInt("active") == 1, money(rs, "fine_balance"));
    }
}
