package com.bns.bnsride.commute;

import com.bns.bnsride.model.User;
import jakarta.persistence.*;

@Entity
@Table(name="commute_profiles")
class CommuteProfile {
    @Id Long id;
    @MapsId @OneToOne(optional=false) @JoinColumn(name="user_id") User student;
    @Column(nullable=false,columnDefinition="TEXT") String timetable;
    boolean offering;
}
