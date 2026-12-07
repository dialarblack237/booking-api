package com.example.booking.domain;

/** CUSTOMER books appointments; STAFF runs a provider's agenda; ADMIN also manages roles and providers. */
public enum Role {
    CUSTOMER,
    STAFF,
    ADMIN;

    public boolean isStaff() {
        return this == STAFF || this == ADMIN;
    }
}
