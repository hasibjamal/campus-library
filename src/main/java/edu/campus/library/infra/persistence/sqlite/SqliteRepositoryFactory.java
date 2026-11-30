package edu.campus.library.infra.persistence.sqlite;

import edu.campus.library.domain.Repository;
import edu.campus.library.domain.catalog.CatalogRepository;
import edu.campus.library.domain.loan.Loan;
import edu.campus.library.domain.member.Member;
import edu.campus.library.domain.room.Room;
import edu.campus.library.domain.room.RoomReservation;
import edu.campus.library.infra.persistence.RepositoryFactory;

import java.nio.file.Path;

/** Third repository family (Abstract Factory): everything in one SQLite database file. */
public class SqliteRepositoryFactory implements RepositoryFactory {
    private final SqliteDatabase db;

    public SqliteRepositoryFactory(Path databaseFile) {
        this.db = new SqliteDatabase(databaseFile);
    }

    @Override
    public Repository<Member> members() {
        return new SqliteMemberRepository(db);
    }

    @Override
    public Repository<Loan> loans() {
        return new SqliteLoanRepository(db);
    }

    @Override
    public Repository<Room> rooms() {
        return new SqliteRoomRepository(db);
    }

    @Override
    public Repository<RoomReservation> roomReservations() {
        return new SqliteRoomReservationRepository(db);
    }

    @Override
    public CatalogRepository catalog() {
        return new SqliteCatalogRepository(db);
    }
}
