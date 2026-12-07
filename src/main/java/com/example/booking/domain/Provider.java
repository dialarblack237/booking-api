package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** A person who serves customers, linked to a STAFF user. Owns weekly hours and days off. */
@Entity
@Table(name = "providers")
public class Provider extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    /** Free minutes kept before and after every booking of this provider. */
    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @OneToMany(mappedBy = "provider", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<WorkingHours> workingHours = new ArrayList<>();

    @OneToMany(mappedBy = "provider", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DayOff> daysOff = new ArrayList<>();

    public Provider() {
    }

    public Provider(User user, String displayName, int bufferMinutes) {
        this.user = user;
        this.displayName = displayName;
        this.bufferMinutes = bufferMinutes;
    }

    /** Replaces the whole weekly schedule. */
    public void replaceWorkingHours(List<WorkingHours> newHours) {
        workingHours.clear();
        workingHours.addAll(newHours);
    }

    public WorkingHours addWorkingHours(DayOfWeek day, LocalTime start, LocalTime end) {
        WorkingHours wh = new WorkingHours(this, day, start, end);
        workingHours.add(wh);
        return wh;
    }

    public DayOff addDayOff(LocalDate date, String reason) {
        DayOff off = new DayOff(this, date, reason);
        daysOff.add(off);
        return off;
    }

    public boolean removeDayOff(Long dayOffId) {
        return daysOff.removeIf(d -> dayOffId.equals(d.getId()));
    }

    public boolean isDayOff(LocalDate date) {
        return daysOff.stream().anyMatch(d -> d.getDate().equals(date));
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public int getBufferMinutes() { return bufferMinutes; }
    public void setBufferMinutes(int bufferMinutes) { this.bufferMinutes = bufferMinutes; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public List<WorkingHours> getWorkingHours() { return workingHours; }
    public List<DayOff> getDaysOff() { return daysOff; }
}
