package edu.campus.library;

import edu.campus.library.domain.loan.Loan;
import edu.campus.library.domain.room.RoomReservation;
import edu.campus.library.infra.persistence.FileRepositoryFactory;
import edu.campus.library.infra.persistence.InMemoryRepositoryFactory;
import edu.campus.library.service.LibraryFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static edu.campus.library.TestFixtures.DAY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Wires the real system through the composition root and runs the main use case via the Facade. */
class AppSmokeTest {
    @TempDir
    Path dir;

    private final ByteArrayOutputStream buf = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(buf, true, StandardCharsets.UTF_8);

    @Test
    void mainUseCaseThroughFacade() {
        LibraryFacade lib = App.build(new InMemoryRepositoryFactory(), DAY, out);
        assertTrue(lib.catalogueTree().contains("[Computing] (3 books)"));
        assertEquals(3, lib.members().size());

        Loan loan = lib.borrow("M-1", "B-1");
        lib.advanceDays(20);
        assertEquals(1, lib.scanOverdue().size());
        lib.returnBook(loan.id());
        String printed = buf.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("[email to aigerim@campus.edu] Overdue notice"));
        assertTrue(printed.contains("[sms to Aigerim Sadykova] Fine charged"));
        assertEquals(new BigDecimal("3.00"), lib.member("M-1").fineBalance());
        assertEquals(new BigDecimal("3.00"), lib.payFine("M-1", new BigDecimal("3.00")));
        assertEquals(4, lib.activity().size());
    }

    @Test
    void roomBookingGoesThroughProxyAndCanBeUndone() {
        LibraryFacade lib = App.build(new InMemoryRepositoryFactory(), DAY, out);
        assertThrows(SecurityException.class, () -> lib.reserveRoom("M-1", "RM-3", DAY, 9, 10, "x"));
        RoomReservation r = lib.reserveRoom("M-3", "RM-3", DAY, 9, 10, "seminar");
        assertEquals(1, lib.reservationsOn(DAY).size());
        lib.cancelRoom(r.id());
        assertTrue(lib.reservationsOn(DAY).isEmpty());
        assertTrue(lib.undo().orElseThrow().startsWith("cancel"));
        assertEquals(r.toString(), lib.reservationsOn(DAY).get(0).toString());
        lib.undo();
        assertTrue(lib.reservationsOn(DAY).isEmpty());
        assertEquals(3, lib.rooms().size());
    }

    @Test
    void fileStoreKeepsDataAndIdsContinue() {
        LibraryFacade first = App.build(new FileRepositoryFactory(dir), DAY, out);
        Loan loan = first.borrow("M-2", "B-2");
        first.addBook("Humanities/History", "SPQR", "Mary Beard", 2015);

        LibraryFacade second = App.build(new FileRepositoryFactory(dir), DAY, out);
        assertEquals(1, second.loans().size());
        assertEquals(1, second.search("SPQR").size());
        assertTrue(!second.isAvailable("B-2"));
        Loan next = second.borrow("M-2", "B-3");
        assertTrue(Long.parseLong(next.id().substring(2)) > Long.parseLong(loan.id().substring(2)));
    }

    @Test
    void crudThroughFacadeKeepsBusinessRules() {
        LibraryFacade lib = App.build(new InMemoryRepositoryFactory(), DAY, out);
        var m = lib.registerMember("Nur Ali", "nur@campus.edu", edu.campus.library.domain.member.MemberType.STUDENT);
        assertEquals("nur@campus.edu", lib.member(m.id()).email());
        lib.updateMember(m.id(), "Nur Alieva", "nur.a@campus.edu");
        assertEquals("Nur Alieva", lib.member(m.id()).name());

        var b = lib.addBook("Art", "Ways of Seeing", "John Berger", 1972);
        lib.updateBook(b.id(), "Ways of Seeing (new)", "John Berger", 1973);
        assertEquals(1973, lib.book(b.id()).year());
        assertTrue(lib.catalogueEntries().stream().anyMatch(e -> e.book().id().equals(b.id()) && e.sectionPath().equals("Art")));

        Loan loan = lib.borrow(m.id(), b.id());
        assertThrows(IllegalStateException.class, () -> lib.deleteBook(b.id()), "book on loan");
        assertThrows(IllegalStateException.class, () -> lib.deleteMember(m.id()), "member has a loan");
        lib.advanceDays(20);
        lib.returnBook(loan.id());
        assertThrows(IllegalStateException.class, () -> lib.deleteMember(m.id()), "member owes a fine");
        lib.payFine(m.id(), new BigDecimal("100"));
        lib.deleteMember(m.id());
        lib.deleteBook(b.id());
        assertThrows(java.util.NoSuchElementException.class, () -> lib.member(m.id()));
        assertThrows(java.util.NoSuchElementException.class, () -> lib.book(b.id()));
        assertThrows(java.util.NoSuchElementException.class, () -> lib.deleteBook("B-404"));

        Loan reserved = lib.reserveBook("M-2", "B-5");
        assertEquals("CANCELLED", lib.cancelReservation(reserved.id()).stateName());
        assertEquals("CANCELLED", lib.loan(reserved.id()).stateName());
        lib.reserveRoom("M-1", "RM-1", DAY, 9, 10, "x");
        assertEquals(1, lib.undoHistory().size());
    }

    @Test
    void authorIndexAndSearch() {
        LibraryFacade lib = App.build(new InMemoryRepositoryFactory(), DAY, out);
        assertTrue(lib.authorIndex().containsKey("Robert C. Martin"));
        assertEquals(2, lib.search("design patterns").size());
        assertEquals(DAY, lib.today());
        Loan l = lib.reserveBook("M-1", "B-4");
        assertEquals("BORROWED", lib.pickUp(l.id()).stateName());
    }
}
