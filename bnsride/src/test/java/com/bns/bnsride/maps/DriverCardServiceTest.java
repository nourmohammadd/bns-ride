package com.bns.bnsride.maps;

import com.bns.bnsride.dto.TripResponse;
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
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DriverCardServiceTest {

    final Map<Long, List<DriverDocument>> docs = new HashMap<>();
    final Map<Long, Trip> tripsById = new HashMap<>();

    // repositories are interfaces: answer only the two methods the service uses
    final DriverDocumentRepository documents = (DriverDocumentRepository) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[]{DriverDocumentRepository.class}, (proxy, m, args) -> {
                if (m.getName().equals("findByUserIdAndTypeOrderByIdDesc")) {
                    List<DriverDocument> out = new ArrayList<>();
                    for (DriverDocument d : docs.getOrDefault((Long) args[0], List.of())) {
                        if (d.getType().equals(args[1])) out.add(d);
                    }
                    return out;
                }
                throw new UnsupportedOperationException(m.getName());
            });
    final TripRepository trips = (TripRepository) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[]{TripRepository.class}, (proxy, m, args) -> {
                if (m.getName().equals("findById")) return Optional.ofNullable(tripsById.get((Long) args[0]));
                throw new UnsupportedOperationException(m.getName());
            });

    // positions are only looked up for instant rides with showPosition, so no matching service is needed here
    final DriverCardService cards = new DriverCardService(documents, trips, null);

    static DriverDocument doc(long id, String type, String status, LocalDate expiry) {
        DriverDocument d = new DriverDocument();
        d.setId(id);
        d.setType(type);
        d.setStatus(status);
        d.setExpiryDate(expiry);
        d.setVehicleMake("Toyota");
        d.setVehicleModel("Corolla " + id);
        d.setVehicleYear(2021);
        d.setVehicleColor("Red");
        d.setVehicleSeats(4);
        d.setPlateNumber("WB4821");
        return d;
    }

    static User driver(long id, String gender) {
        User u = new User();
        u.setId(id);
        u.setFullName("Driver " + id);
        u.setGender(gender);
        return u;
    }

    static TripResponse response(long tripId, long driverId) {
        return new TripResponse(tripId, "Ramallah", "Birzeit University", "2026-11-08T08:00:00", 3, 3, false,
                "OPEN", "Driver " + driverId, 1L, "Birzeit University", "TO_UNIVERSITY", driverId, 4.9, 12,
                "SCHEDULED", true, null, null);
    }

    @Test
    void usesTheNewestApprovedUnexpiredVehicleLicenceAndHidesThePlateInSearch() {
        LocalDate future = LocalDate.now().plusYears(1);
        docs.put(7L, List.of(
                doc(30, "VEHICLE_LICENSE", "NEEDS_REVIEW", future),
                doc(20, "VEHICLE_LICENSE", "APPROVED", LocalDate.now().minusDays(1)), // expired
                doc(10, "VEHICLE_LICENSE", "APPROVED", future)));

        VehicleView search = cards.vehicle(7L, false);
        assertEquals("Corolla 10", search.model());
        assertEquals("Red", search.color());
        assertNull(search.plateNumber());

        assertEquals("WB4821", cards.vehicle(7L, true).plateNumber());
        assertNull(cards.vehicle(99L, true), "no approved licence means no vehicle");
        assertNull(cards.vehicle(null, true));
    }

    @Test
    void verifiedNeedsBothDocumentsApprovedAndValid() {
        LocalDate future = LocalDate.now().plusYears(1);
        docs.put(1L, List.of(doc(1, "VEHICLE_LICENSE", "APPROVED", future)));
        assertFalse(cards.verified(1L));
        docs.put(1L, List.of(doc(1, "VEHICLE_LICENSE", "APPROVED", future),
                doc(2, "DRIVING_LICENSE", "APPROVED", future)));
        assertTrue(cards.verified(1L));
        docs.put(1L, List.of(doc(1, "VEHICLE_LICENSE", "APPROVED", future),
                doc(2, "DRIVING_LICENSE", "REJECTED", future)));
        assertFalse(cards.verified(1L));
    }

    @Test
    void decorateAddsADriverCardToEveryRideAndKeepsTheRest() {
        LocalDate future = LocalDate.now().plusYears(1);
        docs.put(5L, List.of(doc(1, "VEHICLE_LICENSE", "APPROVED", future),
                doc(2, "DRIVING_LICENSE", "APPROVED", future)));
        Trip t = new Trip();
        t.setId(50L);
        t.setDriver(driver(5L, "female"));
        tripsById.put(50L, t);

        SearchView in = new SearchView(false, "note", List.of(new SearchItemView(response(50L, 5L), null)),
                List.of(new SearchItemView(response(51L, 6L), null)), List.of());
        SearchView out = cards.decorate(in, false);

        assertEquals("note", out.note());
        SearchItemView first = out.suitable().get(0);
        assertEquals("FEMALE", first.driver().gender());
        assertTrue(first.driver().verified());
        assertEquals("Toyota", first.driver().vehicle().make());
        assertNull(first.driver().vehicle().plateNumber());
        assertNull(first.driver().approximatePosition());
        // trip 51 is unknown to the repository: returned unchanged
        assertNull(out.notSuitable().get(0).driver());
        assertNull(cards.decorate(null, true));
    }

    @Test
    void driverPositionsAreRoundedToAboutAHundredMetres() {
        TripLiveLocation l = new TripLiveLocation();
        l.setLatitude(31.958234);
        l.setLongitude(35.180987);
        l.setSharing(true);
        PlaceView p = DriverCardService.rounded(l);
        assertEquals(31.958, p.latitude(), 1e-9);
        assertEquals(35.181, p.longitude(), 1e-9);

        l.setSharing(false);
        assertNull(DriverCardService.rounded(l), "a paused driver is not shown");
    }
}
