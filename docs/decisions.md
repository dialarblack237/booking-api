# Design decisions

## 1. Overlap protection in two layers
The service checks for overlapping bookings first so users get a clear message. A unique constraint on `(provider_id, active_start)` is the safety net when two requests arrive at the same instant. Only active bookings carry `active_start`, so cancelled ones free the slot.

## 2. A pure `SlotCalculator`
All availability maths is in one class with no database or Spring dependency. It is the part most likely to hide off-by-one errors, and it is tested with a fixed clock and small, hand-checked cases.

## 3. Instants in the database, a zone for the business day
Bookings are stored as UTC instants. Working hours are local times in the business zone (`Africa/Douala` by default), converted when slots are computed, so the same data is correct whatever the server's time zone.

## 4. A `MailSender` interface
Reminders depend on an interface with an SMTP implementation and a logging implementation. Development and tests never need a mail server, and swapping providers later does not touch the reminder logic.

## 5. Mark a reminder as sent only after sending
If the email fails, the booking stays unreminded and is retried on the next run. The cost is a possible duplicate email if the process dies between sending and saving; that is preferred to a customer silently missing a reminder.

## 6. Roles read from the database, not from the token
The JWT identifies the user; the filter loads the user and role on every request. Role changes apply immediately and a deleted user's token stops working, at the cost of one primary-key lookup per request.

## 7. Route rules in `SecurityConfig`
Access rules are in one file and enforced before controllers run. Ownership rules (a customer sees only their own bookings) stay in the services.

## 8. Customers get 404 for other people's bookings
Asking for someone else's booking answers "not found", so the API does not reveal which booking ids exist.

## 9. The first admin comes from configuration
Public sign-up only creates customers, so two environment variables create the first staff account once at startup.

## 10. One instance for reminders (known limit)
There is no distributed lock on the reminder job. A ShedLock-style lock is on the roadmap; until then run one instance or enable the job on only one.
