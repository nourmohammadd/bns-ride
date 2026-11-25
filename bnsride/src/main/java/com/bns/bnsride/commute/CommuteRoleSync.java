package com.bns.bnsride.commute;

import com.bns.bnsride.model.User;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import java.time.LocalDate;

@Component
public class CommuteRoleSync {
    private final CommuteProfiles profiles;
    private final WeeklyPartners partners;
    private final ObjectMapper json;

    public CommuteRoleSync(CommuteProfiles profiles, WeeklyPartners partners, ObjectMapper json) {
        this.profiles = profiles; this.partners = partners; this.json = json;
    }

    @Transactional
    public void onRoleChanged(User u, String newRole) {
        var today = LocalDate.now();
        if ("PASSENGER".equals(newRole)) {
            partners.deleteAll(partners.findByDriverIdAndUntilDateGreaterThanEqual(u.getId(), today));
            profiles.findById(u.getId()).ifPresent(p -> {
                var t = json.readValue(p.timetable, Timetable.class);
                if (t.offer()) {
                    p.timetable = json.writeValueAsString(new Timetable(t.stop(), t.via(), t.seats(),
                            t.detour(), t.waitMinutes(), t.flex(), t.early(), t.late(), false,
                            t.lectures(), t.skipped()));
                }
                p.offering = false;
                profiles.save(p);
            });
        } else {
            partners.deleteAll(partners.findByRiderIdAndUntilDateGreaterThanEqual(u.getId(), today));
        }
    }
}