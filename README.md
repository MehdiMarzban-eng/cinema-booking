# Marquee · Cinema booking

**[Try the live Spring Boot app](https://marquee-cinema-booking.onrender.com/)** · [Instant browser preview](https://mehdimarzban-eng.github.io/cinema-booking/)

The live app shares seat inventory across visitors through PostgreSQL. The free server may take a minute or more to wake up. The instant preview simulates bookings in one tab and resets on refresh.

What happens when eight people try to reserve the same two seats? Marquee uses PostgreSQL row locks to give one customer the entire reservation. The other seven receive an HTTP 409 and an updated seat map in the browser.

Java 21 · Spring Boot · Spring JDBC · PostgreSQL · Flyway · Docker Compose

## Try it locally

With Docker Compose, run the following from the repository root.

```sh
docker compose up --build
```

Open [Marquee](http://127.0.0.1:8080). Pick a film, a Calgary showtime and up to eight seats. Hold the seats, then confirm or release them. The cinema has three fictional films and a rolling seven-day schedule. Prices are in Canadian dollars.

**Try a race** by opening the same show in two tabs. Select C4 and C5 in both before clicking **Hold seats** in either tab. Hold them in the first tab, then try the second. Release them in the first tab and reload the second to try again.

Run `docker compose down` to stop. The database volume keeps confirmed bookings. The database has no published port. The default password is for local demos only. Set `DB_PASSWORD` before the first start to override it.

### Without Docker

With JDK 21 and Maven 3.9 on an x86-64 machine, the following command starts a temporary PostgreSQL instance and the same web app. Run as a regular user. Closing the process discards the demo data.

```sh
mvn spring-boot:test-run "-Dspring-boot.run.main-class=com.mehdimarzban.cinema.Preview"
```

## How reservations work

- [Flyway](src/main/resources/db/migration/V1__cinema.sql) creates one inventory row per screening and seat. The same seat number can be booked at another showing.
- [BoxOffice](src/main/java/com/mehdimarzban/cinema/BoxOffice.java) locks requested rows in seat order with `SELECT ... FOR UPDATE`. A second query under PostgreSQL's default read-committed isolation sees changes committed while waiting. If any seat is unavailable, the transaction fails as a unit.
- The server calculates prices in cents. A hold expires after five minutes or at showtime, whichever comes first. Expiry is evaluated against database time when seats are read or reserved. No background cleanup job is required to make seats available again.
- Confirmation and release use the same locks. An expired hold cannot take a seat back. Repeating a successful confirmation returns the existing ticket.

## REST API

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/screenings?search=orbit` | Upcoming shows with optional title filter |
| GET | `/api/screenings/{id}/seats` | Seat availability |
| POST | `/api/bookings` | Hold a group of seats |
| GET | `/api/bookings/{id}` | Read a booking by UUID |
| POST | `/api/bookings/{id}/confirm` | Confirm a live hold |
| DELETE | `/api/bookings/{id}` | Release an unconfirmed hold |

Example request body for `POST /api/bookings` using an ID from the screenings endpoint.

```json
{"screeningId": 1, "seats": ["C4", "C5"]}
```

A successful hold returns HTTP 201 with a booking UUID, seats, total in cents, state and expiry. Use the full UUID for follow-up calls. Invalid selections return 400, unknown IDs return 404 and booking conflicts return 409.

## Tests

```sh
mvn verify
```

[Integration tests](src/test/java/com/mehdimarzban/cinema/BookingTests.java) send HTTP requests to the running application with a disposable PostgreSQL database. They cover pricing, input validation, atomic group reservations, expiry and reassignment, independent screenings, past showtimes and eight concurrent requests with opposite seat orders.

## Scope

This is a new AI-assisted implementation inspired by a collaborative undergraduate cinema project. It uses original demo data and artwork. The original coursework, credentials and compiled binaries are excluded.

In the local application anyone with a booking UUID can manage its active hold. There are no customer accounts, payment processing or email deliveries. Refreshing the browser loses the current hold reference, and unconfirmed seats become available at expiry.

## Browser preview

The preview uses the same interface with an [in-memory adapter](docs/demo.js). After changing the Spring web assets, run `node scripts/pages.cjs` and `node scripts/check-demo.cjs` from the project root. GitHub Pages serves the committed `docs/` directory.

## Hosting the full demo

[render.yaml](render.yaml) defines a single free Docker web service with manual deploys. It serves both the UI and API. Use a dedicated empty PostgreSQL database for this public demo. All visitors share its seat inventory.

For a no-spend setup, use a [Render Free](https://render.com/docs/free) workspace without a payment method and a [Neon Free](https://neon.com/pricing) project. Create a Render Blueprint from the repository and supply these values in the dashboard only.

| Variable | Value |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://<direct-host>/<database>?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` |
| `DB_USER` | Database role with schema creation privileges |
| `DB_PASSWORD` | Database role password |

Keep credentials out of the JDBC URL and Git. After deployment, check `/api/screenings` and try the two-tab reservation test on the service URL. Free services may sleep or stop at usage limits.
