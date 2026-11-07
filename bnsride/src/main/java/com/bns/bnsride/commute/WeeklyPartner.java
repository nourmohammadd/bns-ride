package com.bns.bnsride.commute;

import com.bns.bnsride.model.User;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name="weekly_partners",uniqueConstraints=@UniqueConstraint(columnNames={"rider_id","weekday","inbound"}))
class WeeklyPartner {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    @ManyToOne(optional=false) @JoinColumn(name="rider_id") User rider;
    @ManyToOne(optional=false) User driver;
    int weekday;
    boolean inbound;
    LocalDate untilDate;
}
