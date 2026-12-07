package com.example.booking.domain;

import jakarta.persistence.*;

/** Something a customer can book (for example a consultation). Price is in minor currency units. */
@Entity
@Table(name = "services")
public class ServiceOffering extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "price_minor", nullable = false)
    private long priceMinor;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    public ServiceOffering() {
    }

    public ServiceOffering(String name, String description, int durationMinutes, long priceMinor) {
        this.name = name;
        this.description = description;
        this.durationMinutes = durationMinutes;
        this.priceMinor = priceMinor;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public int getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(int durationMinutes) { this.durationMinutes = durationMinutes; }
    public long getPriceMinor() { return priceMinor; }
    public void setPriceMinor(long priceMinor) { this.priceMinor = priceMinor; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
