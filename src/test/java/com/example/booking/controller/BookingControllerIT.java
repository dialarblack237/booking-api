package com.example.booking.controller;

import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BookingControllerIT extends IntegrationTestBase {

    private User customer;
    private User other;
    private User staff;
    private User admin;
    private ServiceOffering service;
    private Provider provider;

    @BeforeEach
    void setUp() {
        customer = saveUser("customer@example.com", Role.CUSTOMER);
        other = saveUser("other@example.com", Role.CUSTOMER);
        staff = saveUser("staff@example.com", Role.STAFF);
        admin = saveUser("admin@example.com", Role.ADMIN);
        service = saveService("Consultation", 30);
        provider = saveProvider(staff, "Dr Staff", 0);
    }

    private String create(User who, Instant start) throws Exception {
        return mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(who))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), start)))
                .andReturn().getResponse().getContentAsString();
    }

    private Booking confirmedBooking(User who, Instant start) {
        Booking b = saveBooking(who, provider, service, start, 30);
        b.confirm();
        return bookingRepository.save(b);
    }

    // ---------- create / lifecycle ----------

    @Test
    void create_returns201_pending_withLocation() throws Exception {
        Instant start = slot(3, 10, 0);
        String body = mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), start)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.customerEmail").value("customer@example.com"))
                .andExpect(jsonPath("$.serviceName").value("Consultation"))
                .andExpect(jsonPath("$.providerName").value("Dr Staff"))
                .andReturn().getResponse().getContentAsString();
        Long id = idOf(body);
        assertThat(bookingRepository.findById(id)).isPresent();
        assertThat(bookingRepository.findWithDetails(id).orElseThrow().getEndTime())
                .isEqualTo(start.plus(Duration.ofMinutes(30)));
    }

    @Test
    void fullLifecycle_create_confirm_thenCompleteOnceStarted() throws Exception {
        String body = create(customer, slot(3, 10, 0));
        Long id = idOf(body);

        mvc.perform(post("/api/v1/bookings/" + id + "/confirm").header("Authorization", bearer(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // the appointment is days away: it cannot be completed yet
        mvc.perform(post("/api/v1/bookings/" + id + "/complete").header("Authorization", bearer(staff)))
                .andExpect(status().isConflict());

        // simulate the passage of time by moving to a booking that already started
        Booking started = confirmedBooking(customer, Instant.now().minus(Duration.ofHours(2)));
        mvc.perform(post("/api/v1/bookings/" + started.getId() + "/complete").header("Authorization", bearer(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(bookingRepository.findById(started.getId()).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.COMPLETED);
    }

    @Test
    void noShow_worksOnAStartedConfirmedBooking() throws Exception {
        Booking started = confirmedBooking(customer, Instant.now().minus(Duration.ofHours(2)));
        mvc.perform(post("/api/v1/bookings/" + started.getId() + "/no-show").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"));
    }

    @Test
    void complete_onAPendingBooking_returns409() throws Exception {
        Booking pending = saveBooking(customer, provider, service, Instant.now().minus(Duration.ofHours(2)), 30);
        mvc.perform(post("/api/v1/bookings/" + pending.getId() + "/complete").header("Authorization", bearer(staff)))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/bookings/" + pending.getId() + "/no-show").header("Authorization", bearer(staff)))
                .andExpect(status().isConflict());
    }

    @Test
    void confirm_twice_returns409() throws Exception {
        Long id = idOf(create(customer, slot(3, 10, 0)));
        mvc.perform(post("/api/v1/bookings/" + id + "/confirm").header("Authorization", bearer(staff)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/bookings/" + id + "/confirm").header("Authorization", bearer(staff)))
                .andExpect(status().isConflict());
    }

    @Test
    void confirm_byACustomer_returns403() throws Exception {
        Long id = idOf(create(customer, slot(3, 10, 0)));
        mvc.perform(post("/api/v1/bookings/" + id + "/confirm").header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void create_withoutToken_returns401() throws Exception {
        mvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(3, 10, 0))))
                .andExpect(status().isUnauthorized());
    }

    // ---------- create: validation ----------

    @Test
    void create_returns400_whenFieldsAreMissing() throws Exception {
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.length()").value(3));
    }

    @Test
    void create_returns400_forATimeNotOnTheSlotGrid() throws Exception {
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(3, 10, 15))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_returns400_outsideWorkingHours() throws Exception {
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(3, 6, 0))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_returns400_forAStartInThePast() throws Exception {
        Instant past = Instant.now().minus(Duration.ofDays(1));
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), past)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("startTime must be in the future"));
    }

    @Test
    void create_returns400_tooFarAhead() throws Exception {
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(200, 10, 0))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_returns404_forUnknownServiceOrProvider() throws Exception {
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(999999L, provider.getId(), slot(3, 10, 0))))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), 999999L, slot(3, 10, 0))))
                .andExpect(status().isNotFound());
    }

    @Test
    void create_returns400_forAnInactiveService() throws Exception {
        service.setActive(false);
        serviceRepository.save(service);
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(3, 10, 0))))
                .andExpect(status().isBadRequest());
    }

    // ---------- create: conflicts ----------

    @Test
    void create_returns409_whenTheProviderIsAlreadyBookedAtThatTime() throws Exception {
        Instant start = slot(3, 10, 0);
        assertThat(create(customer, start)).contains("PENDING");

        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), start)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("this time is no longer available"));
    }

    @Test
    void create_returns409_whenTheCustomerAlreadyHasABookingAtThatTime() throws Exception {
        User staff2 = saveUser("staff2@example.com", Role.STAFF);
        Provider provider2 = saveProvider(staff2, "Dr Two", 0);
        Instant start = slot(3, 10, 0);
        assertThat(create(customer, start)).contains("PENDING");

        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider2.getId(), start)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("you already have a booking at that time"));
    }

    @Test
    void create_returns409_whenTheCustomerHoldsTheMaximumNumberOfBookings() throws Exception {
        saveBooking(customer, provider, service, slot(5, 9, 0), 30);
        saveBooking(customer, provider, service, slot(5, 11, 0), 30);
        saveBooking(customer, provider, service, slot(5, 13, 0), 30);

        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(6, 10, 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("booking limit reached")));
    }

    // ---------- cancel ----------

    @Test
    void cancel_byTheCustomer_freesTheSlot() throws Exception {
        Instant start = slot(3, 10, 0);
        Long id = idOf(create(customer, start));

        mvc.perform(post("/api/v1/bookings/" + id + "/cancel").header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // the same slot can now be booked by someone else
        mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), start)))
                .andExpect(status().isCreated());
    }

    @Test
    void cancel_insideTheWindow_returns409_forACustomer_butStaffCan() throws Exception {
        Booking soon = saveBooking(customer, provider, service, Instant.now().plus(Duration.ofMinutes(30)), 30);

        mvc.perform(post("/api/v1/bookings/" + soon.getId() + "/cancel").header("Authorization", bearer(customer)))
                .andExpect(status().isConflict());
        assertThat(bookingRepository.findById(soon.getId()).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.PENDING);

        mvc.perform(post("/api/v1/bookings/" + soon.getId() + "/cancel").header("Authorization", bearer(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancel_twice_returns409() throws Exception {
        Long id = idOf(create(customer, slot(3, 10, 0)));
        mvc.perform(post("/api/v1/bookings/" + id + "/cancel").header("Authorization", bearer(customer)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/bookings/" + id + "/cancel").header("Authorization", bearer(customer)))
                .andExpect(status().isConflict());
    }

    @Test
    void cancel_someoneElsesBooking_returns404() throws Exception {
        Long id = idOf(create(customer, slot(3, 10, 0)));
        mvc.perform(post("/api/v1/bookings/" + id + "/cancel").header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());
        assertThat(bookingRepository.findById(id).orElseThrow().getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    // ---------- read ----------

    @Test
    void get_ownerAndStaffCanRead_otherCustomerGets404() throws Exception {
        Long id = idOf(create(customer, slot(3, 10, 0)));

        mvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        mvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(staff)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());
    }

    @Test
    void get_unknownBooking_returns404() throws Exception {
        mvc.perform(get("/api/v1/bookings/999999").header("Authorization", bearer(customer)))
                .andExpect(status().isNotFound());
    }

    @Test
    void get_withANonNumericId_returns400() throws Exception {
        mvc.perform(get("/api/v1/bookings/abc").header("Authorization", bearer(customer)))
                .andExpect(status().isBadRequest());
    }

    // ---------- list / pagination / sort whitelist ----------

    @Test
    void listMine_returnsOnlyMyBookings_paged_newestFirstByDefault() throws Exception {
        for (int i = 0; i < 5; i++) {
            saveBooking(customer, provider, service, slot(10 + i, 10, 0), 30);
        }
        saveBooking(other, provider, service, slot(20, 10, 0), 30);

        String body = mvc.perform(get("/api/v1/bookings/me?page=0&size=2").header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.size").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("other@example.com");

        mvc.perform(get("/api/v1/bookings/me?page=2&size=2").header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void listMine_sortsAscending_whenAsked() throws Exception {
        Booking early = saveBooking(customer, provider, service, slot(10, 10, 0), 30);
        saveBooking(customer, provider, service, slot(12, 10, 0), 30);

        mvc.perform(get("/api/v1/bookings/me?sort=startTime,asc").header("Authorization", bearer(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(early.getId()));
    }

    @Test
    void listMine_rejectsAnUnknownSortField_aBadDirection_andBadSizes() throws Exception {
        mvc.perform(get("/api/v1/bookings/me?sort=password").header("Authorization", bearer(customer)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/bookings/me?sort=startTime,sideways").header("Authorization", bearer(customer)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/bookings/me?size=0").header("Authorization", bearer(customer)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/bookings/me?size=101").header("Authorization", bearer(customer)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/bookings/me?page=-1").header("Authorization", bearer(customer)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_locationHeaderPointsAtTheNewBooking() throws Exception {
        String body = mvc.perform(post("/api/v1/bookings")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(service.getId(), provider.getId(), slot(4, 14, 0))))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getContentAsString();
        Long id = idOf(body);
        mvc.perform(get("/api/v1/bookings/" + id).header("Authorization", bearer(customer)))
                .andExpect(status().isOk());
    }
}
