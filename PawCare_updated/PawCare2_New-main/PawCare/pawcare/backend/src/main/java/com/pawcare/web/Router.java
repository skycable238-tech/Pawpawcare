package com.pawcare.web;

import com.pawcare.core.ApiException;
import com.pawcare.service.*;
import java.util.Map;

/** Maps each API request to a service call. Plain Java, so it can be tested without a server. */
public class Router {
    private final AccountService accounts;
    private final ClinicService clinic;
    private final AppointmentService appointments;

    private final PaymentService payments;
    private final RecordService records;
    private final ReportService reports;

    public Router(AccountService accounts, ClinicService clinic, AppointmentService appointments,
                  PaymentService payments, RecordService records, ReportService reports) {
        this.payments = payments;
        this.records = records;
        this.reports = reports;
        this.accounts = accounts;
        this.clinic = clinic;
        this.appointments = appointments;
    }

    private static final Map<String, Object> OK = Map.of("ok", true);

    /** @param path the part after /api/, e.g. "appointments/123/cancel" */
    public Object handle(String method, String path, Map<String, String> query, Map<String, Object> body, String token) {
        String[] p = path.split("/");
        String root = p[0];
        String id = p.length > 1 ? p[1] : null;
        String action = p.length > 2 ? p[2] : null;
        String route = method + " " + root + (id != null ? "/*" : "") + (action != null ? "/" + action : "");

        if (method.equals("POST") && path.equals("auth/register")) return accounts.register(body);
        if (method.equals("POST") && path.equals("auth/login")) return accounts.login(body);

        // Everything below requires a logged-in user.
        Map<String, Object> user = accounts.authenticate(token);

        if (method.equals("POST") && path.equals("auth/logout")) { accounts.logout(user); return OK; }
        if (method.equals("PUT") && path.equals("profile/password")) { accounts.changePassword(user, body); return OK; }

        return switch (route) {
            case "GET profile" -> AccountService.view(user);
            case "PUT profile" -> accounts.updateProfile(user, body);
            case "GET users" -> accounts.listUsers(user);
            case "POST users" -> accounts.adminCreate(user, body);
            case "PUT users/*" -> accounts.setActive(user, id, body);
            case "GET pets" -> clinic.pets(user);
            case "POST pets" -> clinic.savePet(user, null, body);
            case "PUT pets/*" -> clinic.savePet(user, id, body);
            case "DELETE pets/*" -> { clinic.archivePet(user, id); yield OK; }
            case "GET services" -> clinic.services();
            case "POST services" -> clinic.saveService(user, null, body);
            case "PUT services/*" -> clinic.saveService(user, id, body);
            case "GET vets" -> clinic.vets();
            case "GET vets/*/hours" -> clinic.hours(id);
            case "PUT vets/*/hours" -> clinic.saveHours(user, id, body);
            case "GET slots" -> appointments.slots(query.get("vetId"), query.get("serviceId"), query.get("date"), query.get("ignoreId"));
            case "GET appointments" -> appointments.list(user);
            case "POST appointments" -> appointments.book(user, body);
            case "PUT appointments/*" -> appointments.reschedule(user, id, body);
            case "POST appointments/*/cancel" -> appointments.cancel(user, id);
            case "POST appointments/*/status" -> appointments.mark(user, id, body);
            case "DELETE appointments/*" -> { appointments.delete(user, id); yield OK; }
            case "POST appointments/*/pay" -> payments.checkout(user, id);
            case "POST appointments/*/verify" -> payments.verify(user, id);
            case "GET payments" -> payments.list(user);
            case "GET pets/*/records" -> records.history(user, id);
            case "POST pets/*/records" -> records.add(user, id, body);
            case "POST pets/*/photo" -> records.petPhoto(user, id, body);
            case "PUT records/*" -> records.update(user, id, body);
            case "DELETE records/*" -> { records.delete(user, id); yield OK; }
            case "POST records/*/card" -> records.vaccinationCard(user, id, body);
            case "GET reports" -> reports.summary(user);
            default -> throw new ApiException(404, "Not found.");
        };
    }
}
