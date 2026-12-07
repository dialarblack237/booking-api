package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.LocalDate;

/** A date on which a provider does not work (holiday, leave). */
@Entity
@Table(name = "days_off")
public class DayOff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private Provider provider;

    @Column(name = "off_date", nullable = false)
    private LocalDate date;

    @Column(name = "reason", length = 120)
    private String reason;

    public DayOff() {
    }

    public DayOff(Provider provider, LocalDate date, String reason) {
        this.provider = provider;
        this.date = date;
        this.reason = reason;
    }

    public Long getId() { return id; }
    public Provider getProvider() { return provider; }
    public LocalDate getDate() { return date; }
    public String getReason() { return reason; }
}
