package com.bns.bnsride.maps.tracking;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;

/**
 * Who may share and who may see a driver's live location. Decided from the trip and booking
 * status every time, so tracking stops the moment a trip is completed, cancelled (by the driver,
 * an admin or a suspension) or expires, without touching any of those existing code paths.
 */
public final class TrackingPolicy {

    private TrackingPolicy() {
    }

    /** A driver shares while the trip is in progress, or while an instant ride is waiting for/heading to passengers. */
    public static boolean driverMayShare(Trip t) {
        if (t == null) return false;
        String s = t.getStatus();
        if ("IN_PROGRESS".equals(s)) return true;
        return t.isInstant() && ("OPEN".equals(s) || "FULL".equals(s));
    }

    /** Only an accepted passenger of that trip, who was not marked as a no-show, sees the driver. */
    public static boolean passengerMayView(Trip t, Booking b) {
        return b != null
                && b.getTrip() != null && t != null && b.getTrip().getId().equals(t.getId())
                && "CONFIRMED".equals(b.getStatus())
                && !"NO_SHOW".equals(b.getAttendance())
                && driverMayShare(t);
    }

    public static String endedMessage(Trip t) {
        return switch (String.valueOf(t.getStatus())) {
            case "COMPLETED" -> "This trip is completed. Live tracking has ended";
            case "CANCELLED" -> "This trip was cancelled. Live tracking has ended";
            case "EXPIRED" -> "This trip expired. Live tracking has ended";
            case "OPEN", "FULL" -> "Live tracking starts when the driver starts the trip";
            default -> "Live tracking is not available for this trip";
        };
    }
}
