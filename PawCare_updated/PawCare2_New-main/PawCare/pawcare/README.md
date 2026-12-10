# PawCare

Veterinary clinic web system (ReactJS, Spring Boot, Firebase Cloud Firestore).

## Requirements
Java 17 or later, Maven 3.9+, Node.js 20.19+ or 22.12+, a Firebase project.

## Firebase setup
1. In the Firebase console, create a project.
2. Build > Firestore Database > Create database.
3. Project settings > Service accounts > Generate new private key.
4. Save the file as `backend/serviceAccountKey.json`. It is git-ignored. Never commit it.

## Run the backend (PowerShell)
    cd backend
    $env:TOKEN_SECRET="replace-with-any-random-text-of-32-or-more-characters"
    $env:ADMIN_EMAIL="admin@pawcare.test"
    $env:ADMIN_PASSWORD="Admin1234"
    mvn spring-boot:run

On macOS or Linux, use `export NAME="value"` instead of `$env:NAME="value"`.
The first start creates the admin account and three sample services.

## Run the frontend (second terminal)
    cd frontend
    npm install
    npm run dev

Open http://localhost:5173

## First-time flow
1. Log in as the admin. Users > create a VET account.
2. Working hours > choose the vet and add hours.
3. Log out, register a pet owner, add a pet, then book under Appointments.

## Tests
    cd backend
    mvn test

## External systems
Set these before `mvn spring-boot:run`, the same way as `TOKEN_SECRET`. An empty value turns that feature off.
Never commit real keys.

| Variable | For |
|---|---|
| `PAYMONGO_SECRET_KEY` | Online deposits. Use a test key (`sk_test_...`) while developing |
| `PAYMONGO_WEBHOOK_SECRET` | Verifying PayMongo webhooks (`whsk_...`) |
| `SEMAPHORE_API_KEY`, `SEMAPHORE_SENDER_NAME` (optional) | SMS confirmations and reminders |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | Pet photos and vaccination cards |
| `APP_URL` | Frontend address PayMongo returns to (default `http://localhost:5173`) |

PayMongo webhook: event `checkout_session.payment.paid`, URL `https://<public-backend>/api/webhooks/paymongo`.
PayMongo cannot reach localhost. Without a webhook, payment is still checked when the owner returns to the app.

## Booking rules
- Slots start every 30 minutes, inside the vet's hours, up to 90 days ahead.
- A vet cannot have overlapping appointments.
- With PayMongo on, an owner's booking waits for the deposit and is cancelled after 60 minutes unpaid. Admin bookings are confirmed at once.
- SMS reminders go out within 24 hours before an appointment and 7 days before a vaccination is due.
- Vets and admins write medical records; owners read their own pets'. Only the admin deletes records.
- Owners can reschedule or cancel only 24 hours or more before the start. The admin can at any time.
- The admin marks started appointments completed or no-show, and can delete cancelled ones.

## Not yet implemented
Refunds (a paid deposit on a cancelled booking is refunded manually in PayMongo), admin editing of user details,
temporary passwords, schedule-change conflict warnings.
