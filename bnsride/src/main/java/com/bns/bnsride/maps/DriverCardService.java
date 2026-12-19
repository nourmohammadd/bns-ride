package com.bns.bnsride.maps;

import com.bns.bnsride.maps.MapsViews.DriverCardView;
import com.bns.bnsride.maps.MapsViews.PlaceView;
import com.bns.bnsride.maps.MapsViews.SearchItemView;
import com.bns.bnsride.maps.MapsViews.SearchView;
import com.bns.bnsride.maps.MapsViews.VehicleView;
import com.bns.bnsride.model.DriverDocument;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.TripLiveLocation;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.DriverDocumentRepository;
import com.bns.bnsride.repository.TripRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Driver details for the passenger's ride list (added for Instant Booking, as in the project presentation:
 * "displays ETA, vehicle info, and rating").
 *
 * The vehicle comes from the driver's APPROVED vehicle licence that the existing document verification
 * (OCR + admin review) already stores; nothing about verification changes. The plate number is left out of
 * search results and only added to live tracking, which is limited to accepted passengers.
 */
@Service
public class DriverCardService {

    // the document types stored by the existing DriverVerificationService (VEHICLE / DRIVING)
    private static final String VEHICLE_LICENSE = "VEHICLE_LICENSE";
    private static final String DRIVING_LICENSE = "DRIVING_LICENSE";

    private final DriverDocumentRepository documents;
    private final TripRepository trips;
    private final RideMatchingService matching;

    public DriverCardService(DriverDocumentRepository documents, TripRepository trips, RideMatchingService matching) {
        this.documents = documents;
        this.trips = trips;
        this.matching = matching;
    }

    /** The newest approved, unexpired document of this type, if any. */
    private Optional<DriverDocument> approved(Long driverId, String type) {
        LocalDate today = LocalDate.now();
        return documents.findByUserIdAndTypeOrderByIdDesc(driverId, type).stream()
                .filter(d -> "APPROVED".equals(d.getStatus()))
                .filter(d -> d.getExpiryDate() == null || !d.getExpiryDate().isBefore(today))
                .findFirst();
    }

    /** The driver's car, or null when no approved vehicle licence is on file. */
    public VehicleView vehicle(Long driverId, boolean withPlate) {
        if (driverId == null) return null;
        return approved(driverId, VEHICLE_LICENSE)
                .map(d -> new VehicleView(blankToNull(d.getVehicleMake()), blankToNull(d.getVehicleModel()),
                        d.getVehicleYear(), blankToNull(d.getVehicleColor()), d.getVehicleSeats(),
                        withPlate ? blankToNull(d.getPlateNumber()) : null))
                .orElse(null);
    }

    /** Both documents approved and valid today. */
    public boolean verified(Long driverId) {
        return driverId != null
                && approved(driverId, VEHICLE_LICENSE).isPresent()
                && approved(driverId, DRIVING_LICENSE).isPresent();
    }

    /**
     * Adds a driver card to every ride of a search result. With showPosition, instant rides in the
     * suitable list also get the driver's position rounded to about 100 m, for the "drivers nearby" map.
     */
    public SearchView decorate(SearchView view, boolean showPosition) {
        if (view == null) return null;
        Map<Long, DriverCardView> cache = new HashMap<>();
        return new SearchView(view.estimated(), view.note(),
                decorate(view.suitable(), showPosition, cache),
                decorate(view.notSuitable(), false, cache),
                view.withoutLocation());
    }

    private List<SearchItemView> decorate(List<SearchItemView> items, boolean showPosition,
                                          Map<Long, DriverCardView> cache) {
        if (items == null) return List.of();
        List<SearchItemView> out = new ArrayList<>(items.size());
        for (SearchItemView item : items) {
            if (item.trip() == null) {
                out.add(item);
                continue;
            }
            Optional<Trip> trip = trips.findById(item.trip().id());
            if (trip.isEmpty()) {
                out.add(item);
                continue;
            }
            Trip t = trip.get();
            DriverCardView base = cache.computeIfAbsent(t.getDriver().getId(), id -> card(t.getDriver()));
            PlaceView position = null;
            if (showPosition && t.isInstant()) {
                position = matching.freshLocation(t).map(DriverCardService::rounded).orElse(null);
            }
            out.add(item.withDriver(position == null ? base
                    : new DriverCardView(base.gender(), base.verified(), base.vehicle(), position)));
        }
        return out;
    }

    private DriverCardView card(User driver) {
        String gender = driver.getGender() == null || driver.getGender().isBlank()
                ? null : driver.getGender().trim().toUpperCase();
        return new DriverCardView(gender, verified(driver.getId()), vehicle(driver.getId(), false), null);
    }

    // package-private for the unit test
    static PlaceView rounded(TripLiveLocation l) {
        if (!l.hasPosition()) return null;
        return new PlaceView(Math.round(l.getLatitude() * 1000) / 1000.0,
                Math.round(l.getLongitude() * 1000) / 1000.0, "Driver (approximate)");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
