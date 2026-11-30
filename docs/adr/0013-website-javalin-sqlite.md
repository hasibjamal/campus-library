# ADR-0013: Website with Javalin, SQLite and plain HTML/JS

Status: accepted · Date: week 13

## Context
The final defence asks for a working website: frontend and backend code, API endpoints, a connected database and CRUD operations. The core (domain + services + 13 patterns) already exists and must not be rewritten.

## Options
- Backend: (A) Spring Boot, (B) Javalin, (C) the JDK's built-in `HttpServer`.
- Database: (D) SQLite through JDBC, (E) H2, (F) PostgreSQL.
- Frontend: (G) React, (H) plain HTML/CSS/JavaScript served by the backend.

## Decision
**B + D + H.**
- Javalin is a small library, not a framework: we register routes ourselves, there is no dependency injection or classpath scanning, so `App` stays the only composition root and every pattern stays visible (the brief asks for an ADR when a library could hide patterns). Spring Boot would replace our wiring with its own container. The JDK server would need hand-written JSON.
- SQLite is a single file (`data/library.db`), needs no server to install and is a real SQL database. It is the **third repository family** behind `RepositoryFactory`: `SqliteRepositoryFactory` creates JDBC repositories; services did not change.
- Plain HTML/JS needs no build step, so `mvn` and F5 run everything.

## Design
- `web.ApiServer` is an adapter like `ui.ConsoleMenu`: it only translates HTTP/JSON to `LibraryFacade` calls. Business rules stay in services and domain. ArchUnit enforces that `web` never touches `infra` or `java.sql`.
- `JdbcRepository<T>` holds the SQL for save/find/delete once (Template Method); each table subclass only maps columns.
- Domain exceptions map to HTTP codes in one place: not found 404, access 403, rule conflict 409, bad input 400.
- One request at a time (a lock): services are not thread-safe, and a library desk does not need parallel writes.

## Consequences
- New dependencies: javalin, jackson-databind, slf4j-simple, sqlite-jdbc.
- The console app still works (`--store=memory|file|sqlite`).
- `ApiServerTest` exercises every endpoint over real HTTP; `SqliteRepositoryTest` runs the shared repository contract on a real database file.
