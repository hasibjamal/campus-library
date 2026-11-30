package edu.campus.library.web;

import edu.campus.library.App;
import edu.campus.library.infra.persistence.InMemoryRepositoryFactory;
import edu.campus.library.infra.persistence.sqlite.SqliteRepositoryFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static edu.campus.library.TestFixtures.DAY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every endpoint over real HTTP: status codes, JSON bodies and the business rules behind them. */
class ApiServerTest {
    @TempDir
    Path dir;

    private final ByteArrayOutputStream console = new ByteArrayOutputStream();
    private final HttpClient http = HttpClient.newHttpClient();
    private ApiServer server;

    record Res(int status, String body) {
        boolean has(String text) {
            return body.contains(text);
        }
    }

    @BeforeEach
    void start() {
        server = App.startWeb(new InMemoryRepositoryFactory(), DAY, 0,
                new PrintStream(console, true, StandardCharsets.UTF_8), "memory");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private Res call(String method, String path, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + path));
        HttpRequest.BodyPublisher pub = body == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body);
        if (body != null) {
            b.header("Content-Type", "application/json");
        }
        HttpResponse<String> r = http.send(b.method(method, pub).build(), HttpResponse.BodyHandlers.ofString());
        return new Res(r.statusCode(), r.body());
    }

    private Res get(String path) throws Exception {
        return call("GET", path, null);
    }

    private Res post(String path, String json) throws Exception {
        return call("POST", path, json);
    }

    @Test
    void websiteAndHealth() throws Exception {
        Res home = get("/");
        assertEquals(200, home.status());
        assertTrue(home.has("<title>Campus Library</title>"));
        assertEquals(200, get("/app.js").status());
        assertEquals(200, get("/styles.css").status());
        Res health = get("/api/health");
        assertTrue(health.has("\"status\":\"ok\"") && health.has("\"store\":\"memory\"") && health.has("2026-09-01"));
    }

    @Test
    void bookCrud() throws Exception {
        assertTrue(get("/api/books").has("\"id\":\"B-1\""));
        assertTrue(get("/api/books?q=harari").has("Sapiens"));
        assertTrue(!get("/api/books?q=harari").has("Clean Architecture"));

        Res created = post("/api/books", "{\"section\":\"Art/Painting\",\"title\":\"Ways of Seeing\",\"author\":\"John Berger\",\"year\":1972}");
        assertEquals(201, created.status());
        assertTrue(created.has("\"section\":\"Art/Painting\"") && created.has("\"available\":true"));
        String id = created.body().replaceAll(".*\"id\":\"(B-\\d+)\".*", "$1");

        assertTrue(get("/api/books/" + id).has("Ways of Seeing"));
        Res updated = call("PUT", "/api/books/" + id, "{\"title\":\"Ways of Seeing\",\"author\":\"J. Berger\",\"year\":1973}");
        assertEquals(200, updated.status());
        assertTrue(updated.has("\"year\":1973") && updated.has("J. Berger"));
        assertEquals(204, call("DELETE", "/api/books/" + id, null).status());
        assertEquals(404, get("/api/books/" + id).status());
        assertEquals(400, post("/api/books", "{\"section\":\"Art\",\"title\":\"\",\"author\":\"x\",\"year\":2000}").status());
        assertEquals(400, post("/api/books", "{\"title\":\"t\",\"author\":\"x\",\"year\":2000}").status());

        assertTrue(get("/api/catalogue/tree").has("[Computing] (3 books)"));
        assertTrue(get("/api/catalogue/authors").has("Robert C. Martin"));
        Res imported = call("POST", "/api/books/import?format=csv", "s,t,a,y\nArt,SPQR,Mary Beard,2015\nbad line\n");
        assertTrue(imported.has("\"imported\":1") && imported.has("line 3"));
    }

    @Test
    void memberCrudAndFines() throws Exception {
        Res created = post("/api/members", "{\"name\":\"Nur Ali\",\"email\":\"nur@campus.edu\",\"type\":\"student\"}");
        assertEquals(201, created.status());
        String id = created.body().replaceAll(".*\"id\":\"(M-\\d+)\".*", "$1");
        assertTrue(get("/api/members").has("Nur Ali"));
        assertTrue(call("PUT", "/api/members/" + id, "{\"name\":\"Nur Alieva\",\"email\":\"nur.a@campus.edu\"}").has("Nur Alieva"));
        assertEquals(400, post("/api/members", "{\"name\":\"X\",\"email\":\"bad\",\"type\":\"STUDENT\"}").status());
        assertEquals(400, post("/api/members", "{\"name\":\"X\",\"email\":\"x@y\",\"type\":\"ALIEN\"}").status());

        // a loan blocks deletion, a fine blocks it too, paying clears it
        String loan = post("/api/loans", "{\"memberId\":\"" + id + "\",\"bookId\":\"B-1\"}").body()
                .replaceAll(".*\"id\":\"(L-\\d+)\".*", "$1");
        assertEquals(409, call("DELETE", "/api/members/" + id, null).status());
        post("/api/clock/advance", "{\"days\":20}");
        assertTrue(post("/api/loans/" + loan + "/return", null).has("\"fine\":\"3.00\""));
        assertEquals(409, call("DELETE", "/api/members/" + id, null).status());
        assertTrue(post("/api/members/" + id + "/payments", "{\"amount\":\"3.00\"}").has("\"paid\":\"3.00\""));
        assertEquals(204, call("DELETE", "/api/members/" + id, null).status());
        assertEquals(404, get("/api/members/" + id).status());
    }

    @Test
    void loanLifecycleOverHttp() throws Exception {
        Res reserved = post("/api/loans", "{\"memberId\":\"M-1\",\"bookId\":\"B-2\",\"reserveOnly\":true}");
        assertEquals(201, reserved.status());
        assertTrue(reserved.has("\"state\":\"RESERVED\"") && reserved.has("Clean Architecture"));
        String id = reserved.body().replaceAll(".*\"id\":\"(L-\\d+)\".*", "$1");

        assertEquals(409, post("/api/loans", "{\"memberId\":\"M-2\",\"bookId\":\"B-2\"}").status(), "already reserved");
        assertTrue(post("/api/loans/" + id + "/pickup", null).has("\"state\":\"BORROWED\""));
        assertTrue(post("/api/loans/" + id + "/renew", null).has("\"renewals\":1"));
        assertEquals(409, post("/api/loans/" + id + "/renew", null).status(), "second renewal refused");

        post("/api/clock/advance", "{\"days\":40}");
        assertTrue(post("/api/loans/overdue-scan", null).has(id));
        assertTrue(get("/api/loans/" + id).has("\"state\":\"OVERDUE\"") && get("/api/loans/" + id).has("\"daysLate\":12"));
        assertTrue(console.toString(StandardCharsets.UTF_8).contains("Overdue notice"));
        assertTrue(post("/api/loans/" + id + "/return", null).has("\"state\":\"RETURNED\""));
        assertTrue(get("/api/loans?memberId=M-1&state=RETURNED").has(id));
        assertTrue(get("/api/activity").body().contains("RENEWED"));

        String other = post("/api/loans", "{\"memberId\":\"M-2\",\"bookId\":\"B-4\",\"reserveOnly\":true}").body()
                .replaceAll(".*\"id\":\"(L-\\d+)\".*", "$1");
        assertTrue(post("/api/loans/" + other + "/cancel", null).has("CANCELLED"));
        Res refused = post("/api/loans", "{\"memberId\":\"M-1\",\"bookId\":\"B-3\"}");
        assertEquals(409, refused.status(), "M-1 now owes 6.00, over the 5.00 limit");
        assertTrue(refused.has("Unpaid fines"));
        assertEquals(400, post("/api/loans", "{not json").status());
        assertEquals(404, post("/api/loans/L-404/return", null).status());
        assertEquals(400, post("/api/loans", "{\"memberId\":\"M-1\"}").status());
    }

    @Test
    void roomBookingProxyAndUndo() throws Exception {
        assertTrue(get("/api/rooms").has("Faculty Seminar Room"));
        Res refused = post("/api/reservations", "{\"memberId\":\"M-1\",\"roomId\":\"RM-3\",\"date\":\"2026-09-02\",\"from\":9,\"to\":10}");
        assertEquals(403, refused.status());
        assertTrue(refused.has("staff only"));

        Res booked = post("/api/reservations", "{\"memberId\":\"M-1\",\"roomId\":\"RM-1\",\"date\":\"2026-09-02\",\"from\":10,\"to\":12,\"purpose\":\"exam prep\"}");
        assertEquals(201, booked.status());
        String id = booked.body().replaceAll(".*\"id\":\"(R-\\d+)\".*", "$1");
        assertEquals(409, post("/api/reservations", "{\"memberId\":\"M-3\",\"roomId\":\"RM-1\",\"date\":\"2026-09-02\",\"from\":11,\"to\":13}").status());
        assertEquals(400, post("/api/reservations", "{\"memberId\":\"M-3\",\"roomId\":\"RM-1\",\"date\":\"2026-09-02\",\"from\":9,\"to\":14}").status());
        assertEquals(400, post("/api/reservations", "{\"memberId\":\"M-3\",\"roomId\":\"RM-1\",\"date\":\"tomorrow\",\"from\":9,\"to\":10}").status());
        assertTrue(get("/api/reservations?date=2026-09-02").has("Study Room A"));

        assertEquals(204, call("DELETE", "/api/reservations/" + id, null).status());
        assertTrue(!get("/api/reservations?date=2026-09-02").has(id));
        assertTrue(get("/api/undo").has("cancel reservation " + id));
        assertTrue(post("/api/undo", null).has("cancel reservation"));
        assertTrue(get("/api/reservations?date=2026-09-02").has("exam prep"));
        post("/api/undo", null);
        assertTrue(post("/api/undo", null).has("\"undone\":\"\""));
        assertTrue(get("/api/clock").has("2026-09-01"));
    }

    @Test
    void sqliteStoreKeepsDataAcrossRestarts() throws Exception {
        server.stop();
        server = App.startWeb(new SqliteRepositoryFactory(dir.resolve("lib.db")), DAY, 0,
                new PrintStream(console, true, StandardCharsets.UTF_8), "sqlite");
        assertTrue(get("/api/health").has("\"store\":\"sqlite\""));
        post("/api/members", "{\"name\":\"Persisted Reader\",\"email\":\"p@campus.edu\",\"type\":\"STAFF\"}");
        post("/api/loans", "{\"memberId\":\"M-3\",\"bookId\":\"B-6\"}");
        server.stop();

        server = App.startWeb(new SqliteRepositoryFactory(dir.resolve("lib.db")), DAY, 0,
                new PrintStream(console, true, StandardCharsets.UTF_8), "sqlite");
        assertTrue(get("/api/members").has("Persisted Reader"));
        assertTrue(get("/api/loans").has("\"bookId\":\"B-6\""));
        assertTrue(get("/api/books/B-6").has("\"available\":false"));
    }
}
