# Architecture

## Layers

```
HTTP request
   |
   v
JwtAuthFilter  -> loads the user and role from the database
   |
   v
SecurityConfig -> route rules (who may call what)
   |
   v
Controller     -> parses input, validates DTOs, calls one service method
   |
   v
Service        -> booking rules, transactions
   |
   v
Repository     -> Spring Data JPA  ->  PostgreSQL (prod) / H2 (dev, tests)

ReminderJob (scheduler) -> ReminderService -> MailSender (SMTP or log)
```

Controllers stay thin. Rules live in the services; the slot maths lives in `SlotCalculator`, a pure class with no database access, so it is tested with plain inputs and a fixed clock.

## Data model

```
users       (id, email UNIQUE, password, display_name, user_role)
services    (id, name, duration_minutes, price_minor, active)
providers   (id, user_id -> users, display_name, buffer_minutes, active)
working_hours (id, provider_id, day_of_week, start_time, end_time)
days_off    (id, provider_id, off_date)
bookings    (id, customer_id, provider_id, service_id,
             start_time, end_time, status, active_start,
             reminder_sent_at, version)
```

The schema is owned by Flyway (`V1__init.sql`); Hibernate only validates it. `bookings.active_start` is set only while a booking is active (PENDING or CONFIRMED) and is `NULL` otherwise; a unique constraint on `(provider_id, active_start)` therefore stops two active bookings from starting at the same moment for one provider, while cancelled bookings never block a slot.

## Booking flow

`POST /api/v1/bookings` runs in one transaction:

1. service and provider exist and are active
2. start time is in the future and within the maximum advance days
3. the requested interval fits inside one of the provider's working intervals on a day that is not a day off
4. no other active booking of that provider overlaps (the buffer is applied on both sides)
5. the customer has fewer active bookings than the limit and none that overlaps
6. the booking is saved as `PENDING`; if two requests race, the unique constraint rejects the second (HTTP 409)

Staff confirm (`CONFIRMED`) and, once the appointment has started, complete it (`COMPLETED`) or mark `NO_SHOW`. Customers can cancel until the cancellation window starts; staff and admins can cancel any active booking.

## Slot computation

`SlotCalculator` takes a provider's working intervals for a date, the active bookings of that provider, the service duration, the buffer, the slot step and a clock. It walks each working interval in steps from its start, keeps the starts where `[start, start + duration]` fits before the interval ends, does not touch an existing booking enlarged by the buffer, and is not in the past. Working hours are read in the business time zone (`Africa/Douala` by default) and converted to instants.

## Reminders

Every `interval-ms`, `ReminderService.sendDueReminders(now)` selects CONFIRMED bookings starting within `window-hours` whose `reminder_sent_at` is empty and sends each customer one email. A booking is marked as reminded only after its email was sent; a failure is logged and retried on the next run without affecting the others.

## Security model

| Concern | Approach |
|---|---|
| Passwords | BCrypt hashes, never returned |
| Authentication | Signed JWT in `Authorization: Bearer`, stateless |
| Authorisation | Route rules in `SecurityConfig`; user and role loaded from the database on every request |
| Sign-up | Always creates a `CUSTOMER` |
| First admin | From `ADMIN_EMAIL` / `ADMIN_PASSWORD` at startup, only if both are set |
| Secrets | `JWT_SECRET` from the environment; the app refuses to start without a long enough one in prod |
| Errors | Wrong email and wrong password give the same message |

## Testing strategy

| Level | What | Tools |
|---|---|---|
| Unit | Slot maths, status transitions, services, reminders, JWT, paging | JUnit 5, Mockito, AssertJ |
| Integration | Every endpoint group, roles, validation, reminders against the real query | MockMvc, `@SpringBootTest`, H2 |
| Migration | The Flyway script matches the entities | Hibernate `ddl-auto=validate` |

Time is injected as a `Clock`, so cancellation windows and reminder windows are tested with a fixed instant.
