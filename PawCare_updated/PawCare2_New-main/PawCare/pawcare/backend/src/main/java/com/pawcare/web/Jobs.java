package com.pawcare.web;

import com.pawcare.service.NotificationService;
import com.pawcare.service.PaymentService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Automatic work: reminders and releasing unpaid slots. */
@Component
public class Jobs {
    private final NotificationService notifications;
    private final PaymentService payments;

    public Jobs(NotificationService notifications, PaymentService payments) {
        this.notifications = notifications;
        this.payments = payments;
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 300_000)
    public void run() {
        payments.expireUnpaid();
        notifications.sendDueReminders();
    }
}
