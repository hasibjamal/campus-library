package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.loan.Loan;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class SqliteLoanRepository extends JdbcRepository<Loan> {

    public SqliteLoanRepository(SqliteDatabase db) {
        super(db);
    }

    @Override
    protected String table() {
        return "loans";
    }

    @Override
    protected List<String> columns() {
        return List.of("id", "book_id", "member_id", "created_on", "borrowed_on", "due_date",
                "returned_on", "fine", "state", "renewals");
    }

    @Override
    protected void bind(PreparedStatement st, Loan l) throws SQLException {
        st.setString(1, l.id());
        st.setString(2, l.bookId());
        st.setString(3, l.memberId());
        st.setString(4, text(l.createdOn()));
        st.setString(5, text(l.borrowedOn()));
        st.setString(6, text(l.dueDate()));
        st.setString(7, text(l.returnedOn()));
        st.setString(8, l.fine().toPlainString());
        st.setString(9, l.stateName());
        st.setInt(10, l.renewals());
    }

    @Override
    protected Loan map(ResultSet rs) throws SQLException {
        return Loan.restore(rs.getString("id"), rs.getString("book_id"), rs.getString("member_id"),
                date(rs, "created_on"), date(rs, "borrowed_on"), date(rs, "due_date"), date(rs, "returned_on"),
                money(rs, "fine"), rs.getString("state"), rs.getInt("renewals"));
    }
}
