package com.bns.bnsride.service;

import com.bns.bnsride.model.DeviceToken;
import com.bns.bnsride.repository.DeviceTokenRepository;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);

    private final DeviceTokenRepository deviceTokenRepository;
    private boolean enabled = false;

    public PushService(DeviceTokenRepository deviceTokenRepository,
                       @Value("${app.firebase.credentials:}") String credentialsPath) {
        this.deviceTokenRepository = deviceTokenRepository;

        if (credentialsPath == null || credentialsPath.isBlank()) {
            log.warn("Push disabled: app.firebase.credentials is empty");
            return;
        }
        Path path = Paths.get(credentialsPath);
        if (!Files.exists(path)) {
            log.warn("Push disabled: credentials file not found at {}", path.toAbsolutePath());
            return;
        }
        try (InputStream in = Files.newInputStream(path)) {
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(in))
                    .build();
            if (FirebaseApp.getApps().isEmpty()) {
                FirebaseApp.initializeApp(options);
            }
            enabled = true;
            log.info("Push enabled (Firebase initialised)");
        } catch (IOException e) {
            log.error("Push disabled: could not read Firebase credentials", e);
        }
    }

    public void send(Long userId, String type, String title, String body, Long tripId) {
        if (!enabled) return;

        for (DeviceToken device : deviceTokenRepository.findByUserId(userId)) {
            try {
                Message.Builder builder = Message.builder()
                        .setToken(device.getToken())
                        .setNotification(com.google.firebase.messaging.Notification.builder()
                                .setTitle(title)
                                .setBody(body)
                                .build())
                        .putData("type", type)
                        .setAndroidConfig(AndroidConfig.builder()
                                .setPriority(AndroidConfig.Priority.HIGH)
                                .build());
                if (tripId != null) {
                    builder.putData("tripId", String.valueOf(tripId));
                }
                FirebaseMessaging.getInstance().send(builder.build());
            } catch (FirebaseMessagingException e) {
                MessagingErrorCode code = e.getMessagingErrorCode();
                if (code == MessagingErrorCode.UNREGISTERED
                        || code == MessagingErrorCode.INVALID_ARGUMENT) {
                    deviceTokenRepository.delete(device);
                } else {
                    log.warn("Push failed: {}", e.getMessage());
                }
            } catch (RuntimeException e) {
                log.warn("Push failed: {}", e.getMessage());
            }
        }
    }
}