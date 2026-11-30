# REST API

Base URL: `http://localhost:7070`. JSON in and out; dates are `YYYY-MM-DD`.
Errors return `{"status": <code>, "error": "<message>"}`.

| Status | Meaning |
|--------|---------|
| 200 / 201 / 204 | OK / created / deleted |
| 400 | invalid input (missing field, bad date, bad JSON, rule like "max 3 hours") |
| 403 | not allowed (staff-only room, inactive member) |
| 404 | id not found |
| 409 | conflict with a business rule (book on loan, loan limit, unpaid fines, illegal loan state, double booking) |

## Books (CRUD)
| Method | Path | Body | Notes |
|---|---|---|---|
| GET | `/api/books?q=` | – | list; `q` searches title, author, section |
| GET | `/api/books/{id}` | – | one book |
| POST | `/api/books` | `{"section":"Science/Computing","title":"…","author":"…","year":2020}` | missing sections are created |
| PUT | `/api/books/{id}` | `{"title":"…","author":"…","year":2021}` | |
| DELETE | `/api/books/{id}` | – | 409 if reserved or on loan |
| POST | `/api/books/import?format=csv\|tsv` | file content as text | Template Method importers |
| GET | `/api/catalogue/tree` | – | text tree (Visitor) |
| GET | `/api/catalogue/authors` | – | author index (Visitor) |

## Members (CRUD)
| Method | Path | Body | Notes |
|---|---|---|---|
| GET | `/api/members` | – | includes fine balance and active loans |
| GET | `/api/members/{id}` | – | |
| POST | `/api/members` | `{"name":"…","email":"…","type":"STUDENT\|STAFF"}` | |
| PUT | `/api/members/{id}` | `{"name":"…","email":"…"}` | |
| DELETE | `/api/members/{id}` | – | 409 with active loans or unpaid fines |
| POST | `/api/members/{id}/payments` | `{"amount":"3.00"}` | pay fines |

## Loans (create, read, update via state transitions)
| Method | Path | Body | Notes |
|---|---|---|---|
| GET | `/api/loans?memberId=&state=` | – | newest first |
| GET | `/api/loans/{id}` | – | includes `daysLate` |
| POST | `/api/loans` | `{"memberId":"M-1","bookId":"B-1","reserveOnly":false}` | eligibility chain decides |
| POST | `/api/loans/{id}/pickup` | – | RESERVED → BORROWED |
| POST | `/api/loans/{id}/renew` | – | once, not when late |
| POST | `/api/loans/{id}/return` | – | fine by reader type (Strategy) |
| POST | `/api/loans/{id}/cancel` | – | RESERVED → CANCELLED |
| POST | `/api/loans/overdue-scan` | – | flags late loans, sends notices (Observer) |

## Rooms and reservations
| Method | Path | Body | Notes |
|---|---|---|---|
| GET | `/api/rooms` | – | |
| GET | `/api/reservations?date=` | – | default today |
| POST | `/api/reservations` | `{"memberId":"M-1","roomId":"RM-1","date":"2026-12-01","from":10,"to":12,"purpose":"…"}` | Builder + Proxy + Command |
| DELETE | `/api/reservations/{id}` | – | undoable |
| POST | `/api/undo` | – | undo last booking/cancellation |
| GET | `/api/undo` | – | undo history |

## Other
| Method | Path | Notes |
|---|---|---|
| GET | `/api/health` | status, store, today |
| GET | `/api/activity` | loan event log |
| GET | `/api/clock` · POST `/api/clock/advance` `{"days":7}` | simulated date for demos |

Try it from a terminal: `curl http://localhost:7070/api/books`
