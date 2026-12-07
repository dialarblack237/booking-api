package com.example.booking.controller;

import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AvailabilityControllerIT extends IntegrationTestBase {

    private User customer;
    private User staff;
    private ServiceOffering service;
    private Provider provider;

    @BeforeEach
    void setUp() {
        customer = saveUser("customer@example.com", Role.CUSTOMER);
        staff = saveUser("staff@example.com", Role.STAFF);
        service = saveService("Consultation", 30);
        provider = saveProvider(staff, "Dr Staff", 0);   // 08:00-17:00 every day
    }

    private String url(LocalDate date) {
        return "/api/v1/availability?serviceId=" + service.getId() + "&providerId=" + provider.getId()
                + "&date=" + date;
    }

    @Test
    void availability_isPublic_andListsAFullFutureDay() throws Exception {
        // 08:00-17:00 in 30-minute steps with 30-minute slots = 18 starts
        mvc.perform(get(url(dateAhead(5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceId").value(service.getId()))
                .andExpect(jsonPath("$.providerId").value(provider.getId()))
                .andExpect(jsonPath("$.zone").value("Africa/Douala"))
                .andExpect(jsonPath("$.slots.length()").value(18));
    }

    @Test
    void availability_hidesSlotsAlreadyBooked() throws Exception {
        saveBooking(customer, provider, service, slot(5, 10, 0), 30);

        mvc.perform(get(url(dateAhead(5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(17));
    }

    @Test
    void availability_ignoresCancelledBookings() throws Exception {
        var b = saveBooking(customer, provider, service, slot(5, 10, 0), 30);
        b.cancel();
        bookingRepository.save(b);

        mvc.perform(get(url(dateAhead(5))))
                .andExpect(jsonPath("$.slots.length()").value(18));
    }

    @Test
    void availability_isEmptyOnADayOff() throws Exception {
        LocalDate day = dateAhead(5);
        User staff2 = saveUser("staff2@example.com", Role.STAFF);
        Provider off = new Provider(staff2, "Dr Off", 0);
        for (DayOfWeek d : DayOfWeek.values()) {
            off.addWorkingHours(d, LocalTime.of(8, 0), LocalTime.of(17, 0));
        }
        off.addDayOff(day, "Holiday");
        off = providerRepository.save(off);

        mvc.perform(get("/api/v1/availability?serviceId=" + service.getId() + "&providerId=" + off.getId()
                        + "&date=" + day))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(0));
    }

    @Test
    void availability_isEmptyForADateInThePast() throws Exception {
        mvc.perform(get(url(dateAhead(-5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots.length()").value(0));
    }

    @Test
    void availability_rejectsADateTooFarAhead() throws Exception {
        mvc.perform(get(url(dateAhead(200))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void availability_404_forUnknownServiceOrProvider() throws Exception {
        mvc.perform(get("/api/v1/availability?serviceId=999999&providerId=" + provider.getId()
                        + "&date=" + dateAhead(5)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/availability?serviceId=" + service.getId() + "&providerId=999999&date="
                        + dateAhead(5)))
                .andExpect(status().isNotFound());
    }

    @Test
    void availability_400_forMissingOrMalformedParameters() throws Exception {
        mvc.perform(get("/api/v1/availability?serviceId=" + service.getId() + "&providerId=" + provider.getId()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/availability?serviceId=" + service.getId() + "&providerId=" + provider.getId()
                        + "&date=not-a-date"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void availability_400_forAnInactiveProvider() throws Exception {
        provider.setActive(false);
        providerRepository.save(provider);
        mvc.perform(get(url(dateAhead(5))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void availability_longerServiceMeansFewerStarts() throws Exception {
        ServiceOffering hour = saveService("Long session", 60);
        // 60-minute slots between 08:00 and 17:00 on a 30-minute grid = 17 starts
        mvc.perform(get("/api/v1/availability?serviceId=" + hour.getId() + "&providerId=" + provider.getId()
                        + "&date=" + dateAhead(5)))
                .andExpect(jsonPath("$.slots.length()").value(17));
    }
}
