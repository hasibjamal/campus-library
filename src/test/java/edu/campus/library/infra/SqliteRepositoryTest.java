package edu.campus.library.infra;

import edu.campus.library.domain.Repository;
import edu.campus.library.domain.catalog.Book;
import edu.campus.library.domain.catalog.CatalogRepository;
import edu.campus.library.domain.catalog.Section;
import edu.campus.library.domain.loan.Loan;
import edu.campus.library.domain.member.Member;
import edu.campus.library.domain.room.Room;
import edu.campus.library.domain.room.RoomReservation;
import edu.campus.library.domain.fine.DailyCappedFine;
import edu.campus.library.infra.persistence.RepositoryFactory;
import edu.campus.library.infra.persistence.sqlite.SqliteRepositoryFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static edu.campus.library.TestFixtures.DAY;
import static edu.campus.library.TestFixtures.student;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The same repository contract, now on a real SQLite database file. */
class SqliteRepositoryTest extends RepositoryContractTest {
    @TempDir
    Path dir;

    @Override
    protected RepositoryFactory factory() {
        return new SqliteRepositoryFactory(dir.resolve("test.db"));
    }

    private RepositoryFactory reopen() {
        return new SqliteRepositoryFactory(dir.resolve("test.db"));
    }

    @Test
    void memberWithFinesSurvivesReopening() {
        Member m = student("M-1");
        m.addFine(new BigDecimal("3.50"));
        m.deactivate();
        repo.save(m);
        Member back = reopen().members().findById("M-1").orElseThrow();
        assertEquals(new BigDecimal("3.50"), back.fineBalance());
        assertFalse(back.isActive());
        assertEquals("M-1@campus.edu", back.email());
    }

    @Test
    void updateKeepsListOrder() {
        repo.save(student("M-1"));
        repo.save(student("M-2"));
        Member first = student("M-1");
        first.rename("Renamed", "r@campus.edu");
        repo.save(first);
        List<Member> all = reopen().members().findAll();
        assertEquals(List.of("M-1", "M-2"), all.stream().map(Member::id).toList());
        assertEquals("Renamed", all.get(0).name());
    }

    @Test
    void loanStateDatesAndRenewalsArePersisted() {
        Repository<Loan> loans = factory().loans();
        Loan l = new Loan("L-1", "B-1", "M-1", DAY);
        l.pickUp(DAY, 14);
        l.renew(DAY.plusDays(5), 14);
        loans.save(l);
        Loan back = reopen().loans().findById("L-1").orElseThrow();
        assertEquals("BORROWED", back.stateName());
        assertEquals(DAY.plusDays(28), back.dueDate());
        assertEquals(1, back.renewals());
        back.returnItem(DAY.plusDays(30), DailyCappedFine.student());
        loans.save(back);
        Loan returned = reopen().loans().findById("L-1").orElseThrow();
        assertEquals("RETURNED", returned.stateName());
        assertEquals(new BigDecimal("1.00"), returned.fine());
        assertEquals(DAY.plusDays(30), returned.returnedOn());
    }

    @Test
    void roomsAndReservationsArePersisted() {
        factory().rooms().save(new Room("RM-1", "Study Room A", 4, false));
        factory().roomReservations().save(RoomReservation.builder().id("R-1").room("RM-1").bookedBy("M-1")
                .on(DAY).from(10).to(12).purpose("group work").build());
        RepositoryFactory f = reopen();
        assertTrue(f.rooms().findById("RM-1").orElseThrow().capacity() == 4);
        RoomReservation r = f.roomReservations().findById("R-1").orElseThrow();
        assertEquals("group work", r.purpose());
        assertEquals(12, r.endHour());
        f.roomReservations().deleteById("R-1");
        assertTrue(reopen().roomReservations().findAll().isEmpty());
    }

    @Test
    void catalogueTreeKeepsStructureAndOrder() {
        CatalogRepository c = factory().catalog();
        Section root = new Section("Catalogue");
        Section science = new Section("Science");
        science.add(new Section("Computing").add(new Book("B-1", "Design Patterns", "Gamma", 1994))
                .add(new Book("B-2", "Refactoring", "Fowler", 1999)));
        root.add(science).add(new Book("B-3", "Sapiens", "Harari", 2011));
        c.saveRoot(root);

        Section back = reopen().catalog().loadRoot();
        assertEquals("Catalogue", back.name());
        assertEquals(3, back.books().count());
        Section computing = back.subSection("Science").orElseThrow().subSection("Computing").orElseThrow();
        assertEquals(List.of("B-1", "B-2"), computing.books().map(Book::id).toList());
        assertEquals("Sapiens", back.children().get(1).name());

        back.removeBook("B-2");
        CatalogRepository again = reopen().catalog();
        again.saveRoot(back);
        assertEquals(2, reopen().catalog().loadRoot().books().count());
    }
}
