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

    // stored in the notifications list + push
    public void send(User user, String type, String title, String body, Long tripId) {
        if (user == null) return;

        String text = clip(body, 500);

        Notification n = new Notification();
        n.setUser(user);
        n.setType(type);
        n.setTitle(title);
        n.setBody(text);
        n.setTripId(tripId);
        repository.save(n);

        schedulePush(user.getId(), type, title, text, tripId);
    }

    // push only, nothing is stored (used for chat messages)
    public void push(User user, String type, String title, String body, Long tripId) {
        if (user == null) return;
        schedulePush(user.getId(), type, title, clip(body, 200), tripId);
    }

    private void schedulePush(Long userId, String type, String title, String text, Long tripId) {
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

    private static String clip(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    public static String route(Trip t) {
        return t.getFromLocation() + " to " + t.getToLocation();
    }
}