package edu.campus.library.domain;

import edu.campus.library.domain.catalog.Book;
import edu.campus.library.domain.catalog.BookListingReport;
import edu.campus.library.domain.catalog.CatalogEntry;
import edu.campus.library.domain.catalog.Section;
import edu.campus.library.domain.loan.Loan;
import edu.campus.library.domain.member.Member;
import edu.campus.library.domain.member.MemberType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static edu.campus.library.TestFixtures.DAY;
import static edu.campus.library.TestFixtures.student;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Domain support for create/update/delete and for rebuilding rows from a database. */
class CrudSupportTest {

    private Section tree() {
        Section root = new Section("Catalogue");
        Section science = new Section("Science");
        science.add(new Section("Computing").add(new Book("B-1", "Design Patterns", "Gamma", 1994)));
        science.add(new Book("B-2", "Cosmos", "Sagan", 1980));
        return root.add(science).add(new Book("B-3", "Sapiens", "Harari", 2011));
    }

    @Test
    void replaceAndRemoveBooksAnywhereInTheTree() {
        Section root = tree();
        assertTrue(root.replaceBook(new Book("B-1", "Design Patterns (2nd)", "Gamma", 1995)));
        assertEquals("Design Patterns (2nd)", root.findBook("B-1").orElseThrow().title());
        assertFalse(root.replaceBook(new Book("B-9", "x", "y", 2000)));
        assertTrue(root.removeBook("B-1"));
        assertTrue(root.removeBook("B-3"));
        assertFalse(root.removeBook("B-1"));
        assertEquals(1, root.books().count());
    }

    @Test
    void listingVisitorGivesSectionPaths() {
        List<CatalogEntry> entries = tree().accept(new BookListingReport());
        assertEquals(3, entries.size());
        assertEquals("Science/Computing", entries.get(0).sectionPath());
        assertEquals("Science", entries.get(1).sectionPath());
        assertEquals("", entries.get(2).sectionPath());
    }

    @Test
    void memberRenameValidates() {
        Member m = student("M-1");
        m.rename(" New Name ", "new@campus.edu");
        assertEquals("New Name", m.name());
        assertEquals("new@campus.edu", m.email());
        assertThrows(IllegalArgumentException.class, () -> m.rename("", "a@b"));
        assertThrows(IllegalArgumentException.class, () -> m.rename("Name", "no-at-sign"));
    }

    @Test
    void memberAndLoanCanBeRestoredFromColumns() {
        Member m = Member.restore("M-7", "Ann", "ann@campus.edu", MemberType.STAFF, false, new BigDecimal("2.5"));
        assertFalse(m.isActive());
        assertEquals(new BigDecimal("2.50"), m.fineBalance());

        Loan l = Loan.restore("L-1", "B-1", "M-7", DAY, DAY, DAY.plusDays(28), null,
                new BigDecimal("0.00"), "BORROWED", 1);
        assertEquals("BORROWED", l.stateName());
        assertEquals(1, l.renewals());
        assertThrows(IllegalStateException.class, () -> l.renew(DAY.plusDays(3), 28), "already renewed once");
        l.markOverdue(DAY.plusDays(30));
        assertEquals("OVERDUE", l.stateName());
        for (String s : List.of("RESERVED", "RETURNED", "CANCELLED", "OVERDUE")) {
            assertEquals(s, Loan.restore("L-2", "B", "M", DAY, null, null, null, BigDecimal.ZERO, s, 0).stateName());
        }
        assertThrows(IllegalArgumentException.class,
                () -> Loan.restore("L-3", "B", "M", DAY, null, null, null, BigDecimal.ZERO, "LOST", 0));
    }
}
