package com.bns.bnsride.service;

import com.bns.bnsride.model.Notification;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.NotificationRepository;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    public void send(User user, String type, String title, String body, Long tripId) {
        if (user == null) return;
        Notification n = new Notification();
        n.setUser(user);
        n.setType(type);
        n.setTitle(title);
        n.setBody(body.length() > 500 ? body.substring(0, 500) : body);
        n.setTripId(tripId);
        repository.save(n);
    }

    public static String route(Trip t) {
        return t.getFromLocation() + " to " + t.getToLocation();
    }
}