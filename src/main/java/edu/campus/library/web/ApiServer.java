package edu.campus.library.web;

import edu.campus.library.domain.catalog.Book;
import edu.campus.library.domain.catalog.CatalogEntry;
import edu.campus.library.domain.loan.Loan;
import edu.campus.library.domain.member.Member;
import edu.campus.library.domain.member.MemberType;
import edu.campus.library.domain.room.Room;
import edu.campus.library.domain.room.RoomReservation;
import edu.campus.library.service.LibraryFacade;
import edu.campus.library.service.eligibility.LoanRefusedException;
import edu.campus.library.web.Dtos.AdvanceInput;
import edu.campus.library.web.Dtos.BookInput;
import edu.campus.library.web.Dtos.BookView;
import edu.campus.library.web.Dtos.ErrorView;
import edu.campus.library.web.Dtos.LoanInput;
import edu.campus.library.web.Dtos.LoanView;
import edu.campus.library.web.Dtos.MemberInput;
import edu.campus.library.web.Dtos.MemberView;
import edu.campus.library.web.Dtos.PaymentInput;
import edu.campus.library.web.Dtos.ReservationInput;
import edu.campus.library.web.Dtos.ReservationView;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.Handler;
import io.javalin.http.HttpResponseException;
import io.javalin.http.staticfiles.Location;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.locks.ReentrantLock;

/**
 * REST API and website. A thin web adapter over {@link LibraryFacade}: it only
 * translates HTTP and JSON; every rule stays in the service and domain layers.
 */
public class ApiServer {
    private final LibraryFacade library;
    private final String store;
    private final Javalin app;
    /** The services are not thread-safe; one request at a time is plenty for a campus desk. */
    private final ReentrantLock lock = new ReentrantLock();

    public ApiServer(LibraryFacade library, String store) {
        this.library = library;
        this.store = store;
        this.app = Javalin.create(config -> {
            config.showJavalinBanner = false;
            config.staticFiles.add("/public", Location.CLASSPATH);
        });
        routes();
        errors();
    }

    public ApiServer start(int port) {
        app.start(port);
        return this;
    }

    public int port() {
        return app.port();
    }

    public void stop() {
        app.stop();
    }

    // ------------------------------------------------------------------ routes

    private void routes() {
        get("/api/health", ctx -> ctx.json(Map.of("status", "ok", "store", store, "today", library.today().toString())));

        // catalogue (CRUD on books)
        get("/api/books", this::listBooks);
        get("/api/books/{id}", ctx -> ctx.json(bookView(ctx.pathParam("id"))));
        post("/api/books", this::createBook);
        put("/api/books/{id}", this::updateBook);
        delete("/api/books/{id}", ctx -> {
            library.deleteBook(ctx.pathParam("id"));
            ctx.status(204);
        });
        post("/api/books/import", ctx -> ctx.json(library.importBooks(
                orDefault(ctx.queryParam("format"), "csv"), new StringReader(ctx.body()))));
        get("/api/catalogue/tree", ctx -> ctx.contentType("text/plain; charset=utf-8").result(library.catalogueTree()));
        get("/api/catalogue/authors", ctx -> ctx.json(library.authorIndex()));

        // members (CRUD)
        get("/api/members", ctx -> ctx.json(library.members().stream().map(this::memberView).toList()));
        get("/api/members/{id}", ctx -> ctx.json(memberView(library.member(ctx.pathParam("id")))));
        post("/api/members", this::createMember);
        put("/api/members/{id}", ctx -> {
            MemberInput in = body(ctx, MemberInput.class);
            ctx.json(memberView(library.updateMember(ctx.pathParam("id"), in.name(), in.email())));
        });
        delete("/api/members/{id}", ctx -> {
            library.deleteMember(ctx.pathParam("id"));
            ctx.status(204);
        });
        post("/api/members/{id}/payments", ctx -> {
            PaymentInput in = body(ctx, PaymentInput.class);
            BigDecimal paid = library.payFine(ctx.pathParam("id"), new BigDecimal(required(in.amount(), "amount")));
            ctx.json(Map.of("paid", paid.toPlainString(), "member", memberView(library.member(ctx.pathParam("id")))));
        });

        // loans (create, read, update through state transitions)
        get("/api/loans", this::listLoans);
        get("/api/loans/{id}", ctx -> ctx.json(loanView(library.loan(ctx.pathParam("id")))));
        post("/api/loans", this::createLoan);
        post("/api/loans/{id}/pickup", ctx -> ctx.json(loanView(library.pickUp(ctx.pathParam("id")))));
        post("/api/loans/{id}/renew", ctx -> ctx.json(loanView(library.renew(ctx.pathParam("id")))));
        post("/api/loans/{id}/return", ctx -> ctx.json(loanView(library.returnBook(ctx.pathParam("id")))));
        post("/api/loans/{id}/cancel", ctx -> ctx.json(loanView(library.cancelReservation(ctx.pathParam("id")))));
        post("/api/loans/overdue-scan", ctx -> ctx.json(library.scanOverdue().stream().map(this::loanView).toList()));

        // rooms and reservations (create, read, delete, undo)
        get("/api/rooms", ctx -> ctx.json(library.rooms()));
        get("/api/reservations", ctx -> {
            LocalDate day = date(orDefault(ctx.queryParam("date"), library.today().toString()));
            ctx.json(library.reservationsOn(day).stream().map(this::reservationView).toList());
        });
        post("/api/reservations", this::createReservation);
        delete("/api/reservations/{id}", ctx -> {
            library.cancelRoom(ctx.pathParam("id"));
            ctx.status(204);
        });
        post("/api/undo", ctx -> ctx.json(Map.of("undone", library.undo().orElse(""))));
        get("/api/undo", ctx -> ctx.json(library.undoHistory()));

        // activity and simulated clock
        get("/api/activity", ctx -> ctx.json(library.activity()));
        get("/api/clock", ctx -> ctx.json(Map.of("today", library.today().toString())));
        post("/api/clock/advance", ctx -> {
            AdvanceInput in = body(ctx, AdvanceInput.class);
            library.advanceDays(required(in.days(), "days"));
            ctx.json(Map.of("today", library.today().toString()));
        });
    }

    private void listBooks(Context ctx) {
        String q = ctx.queryParam("q");
        String needle = q == null ? "" : q.toLowerCase(Locale.ROOT).trim();
        ctx.json(library.catalogueEntries().stream()
                .filter(e -> needle.isEmpty()
                        || e.book().title().toLowerCase(Locale.ROOT).contains(needle)
                        || e.book().author().toLowerCase(Locale.ROOT).contains(needle)
                        || e.sectionPath().toLowerCase(Locale.ROOT).contains(needle))
                .map(e -> BookView.of(e, library.isAvailable(e.book().id())))
                .toList());
    }

    private void createBook(Context ctx) {
        BookInput in = body(ctx, BookInput.class);
        Book b = library.addBook(required(in.section(), "section"), in.title(), in.author(), required(in.year(), "year"));
        ctx.status(201).json(bookView(b.id()));
    }

    private void updateBook(Context ctx) {
        BookInput in = body(ctx, BookInput.class);
        library.updateBook(ctx.pathParam("id"), in.title(), in.author(), required(in.year(), "year"));
        ctx.json(bookView(ctx.pathParam("id")));
    }

    private void createMember(Context ctx) {
        MemberInput in = body(ctx, MemberInput.class);
        MemberType type;
        try {
            type = MemberType.valueOf(required(in.type(), "type").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("type must be STUDENT or STAFF");
        }
        Member m = library.registerMember(in.name(), in.email(), type);
        ctx.status(201).json(memberView(m));
    }

    private void listLoans(Context ctx) {
        String memberId = ctx.queryParam("memberId");
        String state = ctx.queryParam("state");
        ctx.json(library.loans().stream()
                .filter(l -> memberId == null || l.memberId().equals(memberId))
                .filter(l -> state == null || l.stateName().equalsIgnoreCase(state))
                .sorted(Comparator.comparing(Loan::createdOn).reversed().thenComparing(Loan::id, Comparator.reverseOrder()))
                .map(this::loanView)
                .toList());
    }

    private void createLoan(Context ctx) {
        LoanInput in = body(ctx, LoanInput.class);
        String memberId = required(in.memberId(), "memberId");
        String bookId = required(in.bookId(), "bookId");
        Loan loan = Boolean.TRUE.equals(in.reserveOnly())
                ? library.reserveBook(memberId, bookId)
                : library.borrow(memberId, bookId);
        ctx.status(201).json(loanView(loan));
    }

    private void createReservation(Context ctx) {
        ReservationInput in = body(ctx, ReservationInput.class);
        RoomReservation r = library.reserveRoom(required(in.memberId(), "memberId"), required(in.roomId(), "roomId"),
                in.date() == null || in.date().isBlank() ? library.today() : date(in.date()),
                required(in.from(), "from"), required(in.to(), "to"), orDefault(in.purpose(), "study"));
        ctx.status(201).json(reservationView(r));
    }

    // ------------------------------------------------------------------ views

    private BookView bookView(String bookId) {
        CatalogEntry entry = library.catalogueEntries().stream()
                .filter(e -> e.book().id().equals(bookId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No book " + bookId));
        return BookView.of(entry, library.isAvailable(bookId));
    }

    private MemberView memberView(Member m) {
        int active = (int) library.loans().stream().filter(l -> l.memberId().equals(m.id()) && l.holdsBook()).count();
        return MemberView.of(m, active);
    }

    private LoanView loanView(Loan l) {
        String title = library.catalogueEntries().stream()
                .filter(e -> e.book().id().equals(l.bookId()))
                .map(e -> e.book().title())
                .findFirst().orElse("(deleted book)");
        String name;
        try {
            name = library.member(l.memberId()).name();
        } catch (NoSuchElementException e) {
            name = "(deleted member)";
        }
        return LoanView.of(l, title, name, library.today());
    }

    private ReservationView reservationView(RoomReservation r) {
        String roomName = library.rooms().stream()
                .filter(room -> room.id().equals(r.roomId()))
                .map(Room::name)
                .findFirst().orElse(r.roomId());
        return ReservationView.of(r, roomName);
    }

    // ------------------------------------------------------------------ errors

    private void errors() {
        app.exception(NoSuchElementException.class, (e, ctx) -> error(ctx, 404, e.getMessage()));
        app.exception(SecurityException.class, (e, ctx) -> error(ctx, 403, e.getMessage()));
        app.exception(LoanRefusedException.class, (e, ctx) -> error(ctx, 409, e.getMessage()));
        app.exception(IllegalStateException.class, (e, ctx) -> error(ctx, 409, e.getMessage()));
        app.exception(IllegalArgumentException.class, (e, ctx) -> error(ctx, 400, e.getMessage()));
        app.exception(DateTimeParseException.class, (e, ctx) -> error(ctx, 400, "Dates must look like 2026-12-01"));
        app.exception(HttpResponseException.class, (e, ctx) -> error(ctx, e.getStatus(), e.getMessage()));
        app.exception(Exception.class, (e, ctx) -> error(ctx, 500, "Unexpected error: " + e.getMessage()));
    }

    private static void error(Context ctx, int status, String message) {
        ctx.status(status).json(new ErrorView(status, message == null ? "error" : message));
    }

    // ------------------------------------------------------------------ helpers

    private void get(String path, Handler h) {
        app.get(path, locked(h));
    }

    private void post(String path, Handler h) {
        app.post(path, locked(h));
    }

    private void put(String path, Handler h) {
        app.put(path, locked(h));
    }

    private void delete(String path, Handler h) {
        app.delete(path, locked(h));
    }

    private Handler locked(Handler h) {
        return ctx -> {
            lock.lock();
            try {
                h.handle(ctx);
            } finally {
                lock.unlock();
            }
        };
    }

    /** Parses the JSON body; anything unreadable is the client's mistake (400), not a server error. */
    private static <T> T body(Context ctx, Class<T> type) {
        T value;
        try {
            value = ctx.bodyAsClass(type);
        } catch (Exception e) {   // Jackson may throw checked exceptions through Kotlin code
            throw new IllegalArgumentException("Request body is not valid JSON for " + type.getSimpleName());
        }
        if (value == null) {
            throw new IllegalArgumentException("Request body is required");
        }
        return value;
    }

    private static <T> T required(T value, String field) {
        if (value == null || (value instanceof String s && s.isBlank())) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value;
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static LocalDate date(String s) {
        return LocalDate.parse(s.trim());
    }
}
