# Booking API

A REST API for appointment booking: customers browse services and providers, see real free time slots, book, and cancel; staff confirm and complete appointments; confirmed customers get an email reminder. Built with Spring Boot 4, Java 21 and JWT security.

![CI](https://github.com/dialarblack237/booking-api/actions/workflows/ci.yml/badge.svg)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-6db33f)
![License: MIT](https://img.shields.io/badge/license-MIT-green)

## Features

- **Three roles**: `CUSTOMER` books appointments, `STAFF` runs a provider's agenda, `ADMIN` also creates providers and manages roles.
- **Services and providers**: a service has a duration and a price (in minor units); a provider has weekly working hours (several intervals per day), days off and a buffer between appointments.
- **Availability**: a free-slot endpoint computed by a pure `SlotCalculator` (working hours, days off, existing bookings, buffer, slot grid).
- **Booking lifecycle**: `PENDING` -> `CONFIRMED` -> `COMPLETED` / `NO_SHOW`, or `CANCELLED`, with transitions enforced in one place.
- **Real rules**: cancellation window, maximum active bookings per customer, no overlapping bookings, maximum advance booking.
- **No double booking**: an overlap check in the service plus a database unique constraint as a safety net when two requests race.
- **Email reminders**: a scheduled job emails customers of confirmed bookings starting soon; emails are only logged until you enable SMTP.
- **Security**: BCrypt passwords, signed JWTs, roles read from the database on every request, generic login errors.
- **Consistent errors**: one JSON error shape with per-field details for validation failures.
- **Database migrations with Flyway**; H2 in development, PostgreSQL in production.
- **Interactive docs** with Swagger UI.

## Tech Stack

Java 21, Spring Boot 4.1 (Web MVC, Data JPA, Security, Validation, Actuator, Mail), Hibernate, Flyway, PostgreSQL, H2, JJWT, springdoc-openapi, JUnit 5, Mockito, AssertJ, JaCoCo, Docker, GitHub Actions.

## Project Structure

```
booking-api/
├── src/main/java/com/example/booking/
│   ├── config/        # security rules, properties, clock, scheduling, first-admin bootstrap, dev sample data
│   ├── controller/    # REST endpoints (thin)
│   ├── service/       # business rules (booking, availability, providers, services, users, auth)
│   ├── availability/  # SlotCalculator: pure slot computation
│   ├── reminder/      # reminder service, scheduled job, properties
│   ├── mail/          # MailSender interface, logging and SMTP implementations
│   ├── repository/    # Spring Data JPA
│   ├── domain/        # entities: User, Provider, WorkingHours, DayOff, ServiceOffering, Booking
│   ├── dto/           # request/response records
│   ├── security/      # JWT service and filter
│   ├── exception/     # business exceptions + global handler
│   └── util/          # safe paging
├── src/main/resources/
│   ├── application*.yaml
│   └── db/migration/V1__init.sql
├── src/test/          # unit tests (Mockito) and integration tests (MockMvc + H2)
├── api-tests/booking.http
├── docs/              # architecture and design decisions
├── Dockerfile
├── docker-compose.yml
└── .github/workflows/ci.yml
```

## Quick Start

You need **JDK 21**. Maven is included (`./mvnw`).

```bash
git clone https://github.com/dialarblack237/booking-api.git
cd booking-api
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
```

If `./mvnw` is not executable on your system, run `chmod +x mvnw` or use `sh mvnw spring-boot:run`.

The `dev` profile uses a local H2 file database (`./data/`) and loads **fictional** sample data on first start: an imaginary clinic with three services and two providers (Monday to Friday 09:00-12:00 and 14:00-17:30, Saturday 09:00-12:00). Sample accounts, all with the password `dev-password`:

| Account | Role |
|---|---|
| `admin@example.com` | ADMIN |
| `staff1@example.com`, `staff2@example.com` | STAFF (one provider each) |
| `customer@example.com` | CUSTOMER |

- Swagger UI: http://localhost:8080/swagger-ui.html
- Health check: http://localhost:8080/actuator/health

### Get a staff account

Public sign-up always creates a `CUSTOMER`. To create the first `ADMIN`, set two variables before starting (the password needs at least 8 characters; nothing happens if the user already exists):

```bash
ADMIN_EMAIL=admin@example.com ADMIN_PASSWORD=change-me-123 ./mvnw spring-boot:run
```

Then log in as that admin and promote others with `PATCH /api/v1/users/{id}/role`. To make someone bookable, give them the `STAFF` role, then create a provider linked to that user with `POST /api/v1/providers` and set their hours with `PUT /api/v1/providers/{id}/working-hours`.

### Try it

```bash
# 1. register (returns a token in "accessToken")
curl -s -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"ada@example.com","password":"s3cret-pass","displayName":"Ada"}'

# 2. free slots for service 1 with provider 1 on a weekday (replace the date)
curl -s 'localhost:8080/api/v1/availability?serviceId=1&providerId=1&date=2026-12-14'

# 3. book one of the returned start times (replace TOKEN and startTime)
curl -s -X POST localhost:8080/api/v1/bookings -H 'Authorization: Bearer TOKEN' \
  -H 'Content-Type: application/json' \
  -d '{"serviceId":1,"providerId":1,"startTime":"2026-12-14T08:00:00Z"}'

# 4. staff confirms it (log in as staff1@example.com and use that token; 1 is the booking id)
curl -s -X POST localhost:8080/api/v1/bookings/1/confirm -H 'Authorization: Bearer STAFF_TOKEN'
```

Times are ISO-8601 instants (UTC, `Z`). The availability response also tells you the business time zone. More requests are in [`api-tests/booking.http`](api-tests/booking.http).

## API Endpoints

All paths start with `/api/v1`. Roles come from `SecurityConfig`; "signed in" means any valid token.

| Method | Path | Who | Description |
|---|---|---|---|
| POST | `/auth/register` | public | Create a CUSTOMER account, returns a token (201) |
| POST | `/auth/login` | public | Log in, returns a token |
| GET | `/users/me` | signed in | Current user and role |
| PATCH | `/users/{id}/role` | ADMIN | Change a user's role (not your own) |
| GET | `/services` | public | List services (`includeInactive`, `page`, `size`, `sort`) |
| GET | `/services/{id}` | public | One service |
| POST | `/services` | STAFF, ADMIN | Create a service |
| PUT | `/services/{id}` | STAFF, ADMIN | Update a service |
| DELETE | `/services/{id}` | STAFF, ADMIN | Deactivate a service (soft delete) |
| GET | `/providers` | public | List providers (`includeInactive`, `page`, `size`, `sort`) |
| GET | `/providers/{id}` | public | One provider with hours and days off |
| POST | `/providers` | ADMIN | Create a provider for a STAFF user |
| PUT | `/providers/{id}` | ADMIN | Update name, buffer, active flag |
| PUT | `/providers/{id}/working-hours` | STAFF (own), ADMIN | Replace the weekly working hours |
| POST | `/providers/{id}/days-off` | STAFF (own), ADMIN | Add a day off |
| DELETE | `/providers/{id}/days-off/{dayOffId}` | STAFF (own), ADMIN | Remove a day off |
| GET | `/providers/{id}/agenda?date=` | STAFF, ADMIN | All bookings of a provider on a date |
| GET | `/availability?serviceId=&providerId=&date=` | public | Free slots for a day |
| POST | `/bookings` | signed in | Book a slot (`serviceId`, `providerId`, `startTime`) |
| GET | `/bookings/me` | signed in | My bookings (paginated) |
| GET | `/bookings/{id}` | owner, STAFF, ADMIN | One booking (404 for anyone else) |
| POST | `/bookings/{id}/cancel` | owner, STAFF, ADMIN | Cancel a booking (customers: within the cancellation window rule) |
| POST | `/bookings/{id}/confirm` | STAFF, ADMIN | PENDING -> CONFIRMED |
| POST | `/bookings/{id}/complete` | STAFF, ADMIN | CONFIRMED -> COMPLETED (after the start time) |
| POST | `/bookings/{id}/no-show` | STAFF, ADMIN | CONFIRMED -> NO_SHOW (after the start time) |

"STAFF (own)" means a staff member can only manage the provider linked to their own account; an admin can manage any provider.

Sortable fields: services `name, durationMinutes, priceMinor`; providers `displayName, createdAt`; bookings `startTime, createdAt, status`. Example: `?sort=startTime,desc`. Page size is capped at 100 (default 20).

### Error format

```json
{
  "timestamp": "2026-12-10T10:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "validation failed",
  "path": "/api/v1/bookings",
  "details": [{ "field": "startTime", "message": "startTime is required" }]
}
```

| Status | Meaning |
|---|---|
| 400 | Invalid input (validation, bad paging or sort, time in the past, not an offered slot, too far ahead) |
| 401 | Missing, invalid or expired token, or wrong login |
| 403 | Signed in but the role is not allowed (or a staff member touching another provider) |
| 404 | Not found (also used when a customer asks for someone else's booking) |
| 409 | Rule conflict: slot taken, booking limit reached, too late to cancel, invalid status change, duplicate email or name |
| 500 | Unexpected error; the message never leaks details |

## Booking rules

Defaults come from `application.yaml` (`app.booking.*`) and can be changed there.

| Rule | Default |
|---|---|
| Business time zone (working hours and "a day") | `Africa/Douala` (`BOOKING_ZONE`) |
| Customer cancellation window | at least 2 hours before the start; staff and admin can cancel any active booking at any time |
| Active bookings per customer (PENDING or CONFIRMED, not yet ended) | 3 |
| Buffer between appointments | per provider (`bufferMinutes`, 0 to 120), applied on both sides of an existing booking |
| Slot step (distance between proposed start times) | 30 minutes, counted from the start of each working interval |
| Maximum advance booking | 90 days |
| Overlapping bookings | not allowed for the same provider (with buffer) or for the same customer |
| Booking in the past | not allowed |
| Complete / no-show | only once the appointment has started |
| Service duration | 5 to 480 minutes |
| Own role | an admin cannot change their own role |

Reminders:

| Rule | Default |
|---|---|
| Reminder window | CONFIRMED bookings starting within 24 hours (`app.reminders.window-hours`) |
| Job interval | 60000 ms between runs (`app.reminders.interval-ms`) |
| Job switch | enabled (`app.reminders.enabled`) |

## Configuration

| Variable / property | Required | Default | Description |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | no | `dev` | `dev` (H2) or `prod` (PostgreSQL) |
| `DB_URL` | prod | none | JDBC URL, e.g. `jdbc:postgresql://host:5432/booking` |
| `DB_USERNAME` | prod | none | Database user |
| `DB_PASSWORD` | prod | none | Database password |
| `JWT_SECRET` | prod | none | At least 32 characters. The app refuses to start without it |
| `JWT_EXPIRY_SECONDS` | no | `3600` | Token lifetime |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | no | empty | Creates the first ADMIN at startup (password at least 8 characters) |
| `BOOKING_ZONE` | no | `Africa/Douala` | Business time zone (`app.booking.zone`) |
| `PORT` | no | `8080` | HTTP port |
| `MAIL_ENABLED` | no | `false` | `true` sends real emails through SMTP (`app.mail.enabled`); otherwise they are logged |
| `MAIL_HOST` | if mail enabled | `localhost` | SMTP host |
| `MAIL_PORT` | no | `587` | SMTP port |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | if mail enabled | empty | SMTP credentials |
| `MAIL_FROM` | no | `no-reply@example.com` | Sender address (`app.mail.from`) |
| `app.reminders.enabled` | no | `true` | Run the reminder job |
| `app.reminders.window-hours` | no | `24` | How far ahead to remind |
| `app.reminders.interval-ms` | no | `60000` | Pause between runs |
| `app.booking.cancellation-window-hours` | no | `2` | See Booking rules |
| `app.booking.max-active-per-customer` | no | `3` | See Booking rules |
| `app.booking.slot-step-minutes` | no | `30` | See Booking rules |
| `app.booking.max-advance-days` | no | `90` | See Booking rules |

The `app.*` properties without an environment variable are set in `application.yaml` (or with the usual Spring mechanisms such as `APP_REMINDERS_ENABLED=false`). A template is in [`.env.example`](.env.example). Never commit a real `.env`.

## Email reminders

`ReminderJob` runs on a fixed delay (`app.reminders.interval-ms`). On each run `ReminderService` looks for `CONFIRMED` bookings that start within the next `window-hours`, have not been reminded yet, and sends one email to the customer through the `MailSender` interface. A booking is marked as reminded (`reminder_sent_at`) only after the email is sent; if sending fails for one booking, the error is logged, that booking is retried on the next run, and the others are not affected. Each booking gets at most one reminder.

With `MAIL_ENABLED=false` (the default) the email is written to the log instead of being sent, so you can see the flow without an SMTP server. With `MAIL_ENABLED=true` and the `MAIL_*` variables set, `SmtpMailSender` delivers it.

**Single-instance limitation.** The job has no distributed lock. If you run two instances against the same database, both can pick the same booking in the same moment and the customer may receive two emails. Run one instance, or set `app.reminders.enabled=false` on all but one. Using a ShedLock-style lock is on the roadmap.

## Running with Docker

```bash
cp .env.example .env            # then edit the values (DB_PASSWORD and JWT_SECRET are required)
docker compose up --build
```

This starts PostgreSQL and the API on http://localhost:8080 using the `prod` profile. Set `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env` to create your first administrator.

## Running tests

```bash
./mvnw verify
```

The suite contains 267 tests (counted from the `@Test` and `@ParameterizedTest` annotations; the first CI run is still pending, so they have not been confirmed passing yet):

- **Unit tests** (Mockito, no database): slot calculator, booking, availability, provider and reminder services, status transitions, JWT, paging, mail.
- **Integration tests** (MockMvc, H2): every endpoint group, role restrictions, validation, the first-admin bootstrap and the reminder flow.
- **Migration test**: runs the real Flyway script and asks Hibernate to validate the entities against it.

Surefire is configured to run `*Test`, `*Tests` and `*IT` classes. A coverage report is written to `target/site/jacoco/index.html`.

## Documentation

- [Architecture](docs/architecture.md)
- [Design decisions](docs/decisions.md)

## Roadmap

- [ ] Distributed lock for the reminder job (ShedLock-style) to allow several instances
- [ ] Waiting list when a slot is taken
- [ ] Rescheduling instead of cancel and rebook
- [ ] Per-provider service lists
- [ ] Refresh tokens and logout
- [ ] Rate limiting on login
- [ ] Deploy a public demo

## Author

**Alvares Arcel DIFFOUO**, Douala, Cameroon. GitHub: [@dialarblack237](https://github.com/dialarblack237)

License: MIT (2026).
