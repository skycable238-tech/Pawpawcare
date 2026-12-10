package com.pawcare;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.cloud.FirestoreClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pawcare.core.*;
import com.pawcare.integration.*;
import com.pawcare.service.*;
import com.pawcare.store.FirestoreStore;
import com.pawcare.web.Router;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@SpringBootApplication
@EnableScheduling
public class PawCareApplication {
    public static void main(String[] args) {
        SpringApplication.run(PawCareApplication.class, args);
    }

    @Bean
    Clock clock() { return Clock.system(ZoneId.of("Asia/Manila")); }

    @Bean
    Store store(@Value("${pawcare.firebase-key}") String keyPath) throws IOException {
        try (InputStream key = new FileInputStream(keyPath)) {
            FirebaseApp.initializeApp(FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(key)).build());
        }
        return new FirestoreStore(FirestoreClient.getFirestore());
    }

    @Bean
    Passwords passwords() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        return new Passwords() {
            public String hash(String raw) { return encoder.encode(raw); }
            public boolean matches(String raw, String hash) { return encoder.matches(raw, hash); }
        };
    }

    @Bean
    Tokens tokens(@Value("${pawcare.token-secret}") String secret, Clock clock) { return new Tokens(secret, clock); }

    @Bean
    AccountService accountService(Store s, Passwords p, Tokens t, Clock c) { return new AccountService(s, p, t, c); }

    @Bean
    ClinicService clinicService(Store s, Clock c) { return new ClinicService(s, c); }

    @Bean
    Json json(ObjectMapper mapper) {
        return new Json() {
            public String write(Object value) {
                try {
                    return mapper.writeValueAsString(value);
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException(e);
                }
            }

            public Map<String, Object> read(String text) {
                try {
                    return mapper.readValue(text, new TypeReference<Map<String, Object>>() {});
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException("Unreadable reply from an external system", e);
                }
            }
        };
    }

    @Bean
    Http http() { return new JdkHttp(); }

    @Bean
    PaymentGateway paymentGateway(Http http, Json json, @Value("${pawcare.paymongo.secret-key}") String key,
                                  @Value("${pawcare.paymongo.webhook-secret}") String webhookSecret) {
        return new PayMongo(http, json, key, webhookSecret);
    }

    @Bean
    SmsSender smsSender(Http http, @Value("${pawcare.semaphore.api-key}") String key,
                        @Value("${pawcare.semaphore.sender-name}") String sender) {
        return new Semaphore(http, key, sender);
    }

    @Bean
    ImageStore imageStore(Http http, Json json, Clock clock, @Value("${pawcare.cloudinary.cloud-name}") String cloud,
                          @Value("${pawcare.cloudinary.api-key}") String key,
                          @Value("${pawcare.cloudinary.api-secret}") String secret) {
        return new Cloudinary(http, json, clock, cloud, key, secret);
    }

    @Bean
    NotificationService notificationService(Store s, SmsSender sms, Clock c) { return new NotificationService(s, sms, c); }

    @Bean
    PaymentService paymentService(Store s, PaymentGateway g, NotificationService n, Clock c,
                                  @Value("${pawcare.app-url}") String appUrl) {
        return new PaymentService(s, g, n, c, appUrl);
    }

    @Bean
    AppointmentService appointmentService(Store s, ClinicService cs, Clock c, PaymentService p, NotificationService n) {
        return new AppointmentService(s, cs, c, p, n);
    }

    @Bean
    RecordService recordService(Store s, ClinicService cs, ImageStore i, Clock c) { return new RecordService(s, cs, i, c); }

    @Bean
    ReportService reportService(Store s, AppointmentService a, Clock c) { return new ReportService(s, a, c); }

    @Bean
    Router router(AccountService a, ClinicService c, AppointmentService p, PaymentService pay,
                  RecordService rec, ReportService rep) {
        return new Router(a, c, p, pay, rec, rep);
    }

    @Bean
    CommandLineRunner seed(AccountService accounts, ClinicService clinic,
                           @Value("${pawcare.admin-email}") String email,
                           @Value("${pawcare.admin-password}") String password) {
        return args -> {
            accounts.seedAdmin(email, password);
            clinic.seedServices();
        };
    }
}
