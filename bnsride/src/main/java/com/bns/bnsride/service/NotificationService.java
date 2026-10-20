package com.bns.bnsride.service;

import com.bns.bnsride.model.Notification;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class NotificationService {

    private final NotificationRepository repository;
    private final PushService pushService;

    public NotificationService(NotificationRepository repository, PushService pushService) {
        this.repository = repository;
        this.pushService = pushService;
    }

    public void send(User user, String type, String title, String body, Long tripId) {
        if (user == null) return;

        String text = body.length() > 500 ? body.substring(0, 500) : body;

        Notification n = new Notification();
        n.setUser(user);
        n.setType(type);
        n.setTitle(title);
        n.setBody(text);
        n.setTripId(tripId);
        repository.save(n);

        final Long userId = user.getId();
        Runnable push = () -> pushService.send(userId, type, title, text, tripId);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            push.run();
                        }
                    });
        } else {
            push.run();
        }
    }

    public static String route(Trip t) {
        return t.getFromLocation() + " to " + t.getToLocation();
    }
}