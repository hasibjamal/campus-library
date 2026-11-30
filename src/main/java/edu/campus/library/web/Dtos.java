package edu.campus.library.web;

import edu.campus.library.domain.catalog.CatalogEntry;
import edu.campus.library.domain.loan.Loan;
import edu.campus.library.domain.member.Member;
import edu.campus.library.domain.room.RoomReservation;

import java.time.LocalDate;

/** JSON shapes of the REST API. Views go out, inputs come in. Dates are ISO strings. */
public final class Dtos {
    private Dtos() {
    }

    public record BookView(String id, String title, String author, int year, String section, boolean available) {
        static BookView of(CatalogEntry e, boolean available) {
            return new BookView(e.book().id(), e.book().title(), e.book().author(), e.book().year(),
                    e.sectionPath(), available);
        }
    }

    public record BookInput(String section, String title, String author, Integer year) {
    }

    public record MemberView(String id, String name, String email, String type, boolean active,
                             String fineBalance, int activeLoans) {
        static MemberView of(Member m, int activeLoans) {
            return new MemberView(m.id(), m.name(), m.email(), m.type().name(), m.isActive(),
                    m.fineBalance().toPlainString(), activeLoans);
        }
    }

    public record MemberInput(String name, String email, String type) {
    }

    public record PaymentInput(String amount) {
    }

    public record LoanView(String id, String bookId, String bookTitle, String memberId, String memberName,
                           String state, String createdOn, String borrowedOn, String dueDate, String returnedOn,
                           String fine, int renewals, long daysLate) {
        static LoanView of(Loan l, String bookTitle, String memberName, LocalDate today) {
            return new LoanView(l.id(), l.bookId(), bookTitle, l.memberId(), memberName, l.stateName(),
                    str(l.createdOn()), str(l.borrowedOn()), str(l.dueDate()), str(l.returnedOn()),
                    l.fine().toPlainString(), l.renewals(), l.holdsBook() ? l.daysLate(today) : 0);
        }
    }

    public record LoanInput(String memberId, String bookId, Boolean reserveOnly) {
    }

    public record ReservationView(String id, String roomId, String roomName, String memberId, String date,
                                  int startHour, int endHour, String purpose) {
        static ReservationView of(RoomReservation r, String roomName) {
            return new ReservationView(r.id(), r.roomId(), roomName, r.memberId(), r.date().toString(),
                    r.startHour(), r.endHour(), r.purpose());
        }
    }

    public record ReservationInput(String memberId, String roomId, String date, Integer from, Integer to,
                                   String purpose) {
    }

    public record AdvanceInput(Integer days) {
    }

    public record ErrorView(int status, String error) {
    }

    private static String str(LocalDate d) {
        return d == null ? null : d.toString();
    }
}
