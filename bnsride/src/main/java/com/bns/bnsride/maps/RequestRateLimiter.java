package com.bns.bnsride.maps;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-user sliding-window limit for the endpoints that call (billed) Google APIs or are polled.
 * In-memory, which is enough for the single server this project runs on.
 */
@Component
public class RequestRateLimiter {

    private static final long WINDOW_MS = 60_000;

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public void check(String bucket, String user, int perMinute) {
        long now = System.currentTimeMillis();
        Deque<Long> q = hits.computeIfAbsent(bucket + "|" + user, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < now - WINDOW_MS) q.pollFirst();
            if (q.size() >= perMinute) {
                throw new ApiProblem(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many requests. Please wait a moment and try again", "RATE_LIMITED");
            }
            q.addLast(now);
        }
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    Long last = e.getValue().peekLast();
                    return last == null || last < now - WINDOW_MS;
                }
            });
        }
    }
}
