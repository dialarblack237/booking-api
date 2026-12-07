package com.example.booking.controller;

import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProviderControllerIT extends IntegrationTestBase {

    private User customer;
    private User staff;
    private User admin;

    @BeforeEach
    void setUp() {
        customer = saveUser("customer@example.com", Role.CUSTOMER);
        staff = saveUser("staff@example.com", Role.STAFF);
        admin = saveUser("admin@example.com", Role.ADMIN);
    }

    private static String createJson(Long userId, String name, int buffer) {
        return "{ \"userId\": " + userId + ", \"displayName\": \"" + name + "\", \"bufferMinutes\": " + buffer + " }";
    }

    private static final String HOURS = """
            { "intervals": [
              { "dayOfWeek": "TUESDAY", "startTime": "14:00", "endTime": "17:00" },
              { "dayOfWeek": "MONDAY", "startTime": "08:00", "endTime": "12:00" },
              { "dayOfWeek": "MONDAY", "startTime": "13:00", "endTime": "16:00" }
            ] }
            """;

    // ---------- read ----------

    @Test
    void list_isPublic_andHidesInactiveProviders() throws Exception {
        saveProvider(staff, "Dr Active", 0);
        User staff2 = saveUser("staff2@example.com", Role.STAFF);
        Provider off = saveProvider(staff2, "Dr Off", 0);
        off.setActive(false);
        providerRepository.save(off);

        mvc.perform(get("/api/v1/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].displayName").value("Dr Active"));
        mvc.perform(get("/api/v1/providers?includeInactive=true").header("Authorization", bearer(customer)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/providers?includeInactive=true").header("Authorization", bearer(staff)))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void list_sortsByNameAndRejectsOtherFields() throws Exception {
        User s2 = saveUser("s2@example.com", Role.STAFF);
        saveProvider(staff, "Beta", 0);
        saveProvider(s2, "Alpha", 0);

        mvc.perform(get("/api/v1/providers"))
                .andExpect(jsonPath("$.content[0].displayName").value("Alpha"));
        mvc.perform(get("/api/v1/providers?sort=displayName,desc"))
                .andExpect(jsonPath("$.content[0].displayName").value("Beta"));
        mvc.perform(get("/api/v1/providers?sort=bufferMinutes"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void get_isPublic_withWorkingHours_andUnknownIs404() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 15);
        mvc.perform(get("/api/v1/providers/" + p.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Dr Staff"))
                .andExpect(jsonPath("$.bufferMinutes").value(15))
                .andExpect(jsonPath("$.workingHours.length()").value(7));
        mvc.perform(get("/api/v1/providers/999999"))
                .andExpect(status().isNotFound());
    }

    // ---------- create / update ----------

    @Test
    void create_asAdmin_returns201_forAStaffUser() throws Exception {
        mvc.perform(post("/api/v1/providers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(staff.getId(), " Dr New ", 10)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("Dr New"))
                .andExpect(jsonPath("$.bufferMinutes").value(10))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(header().exists("Location"));
        assertThat(providerRepository.existsByUserId(staff.getId())).isTrue();
    }

    @Test
    void create_isAdminOnly() throws Exception {
        mvc.perform(post("/api/v1/providers")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(staff.getId(), "Dr X", 0)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/providers")
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(staff.getId(), "Dr X", 0)))
                .andExpect(status().isUnauthorized());
        assertThat(providerRepository.count()).isZero();
    }

    @Test
    void create_returns400_whenTheLinkedUserIsNotStaff() throws Exception {
        mvc.perform(post("/api/v1/providers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(customer.getId(), "Dr X", 0)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_returns404_forAnUnknownUser_and409_forADuplicate() throws Exception {
        mvc.perform(post("/api/v1/providers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(999999L, "Dr X", 0)))
                .andExpect(status().isNotFound());

        saveProvider(staff, "Dr Staff", 0);
        mvc.perform(post("/api/v1/providers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(staff.getId(), "Dr Again", 0)))
                .andExpect(status().isConflict());
    }

    @Test
    void create_returns400_forInvalidFields() throws Exception {
        mvc.perform(post("/api/v1/providers")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson(staff.getId(), "", 500)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.length()").value(2));
    }

    @Test
    void update_asAdmin_changesAndDeactivates_butStaffCannot() throws Exception {
        Provider p = saveProvider(staff, "Dr Old", 0);

        mvc.perform(put("/api/v1/providers/" + p.getId())
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"displayName\": \"Nope\", \"bufferMinutes\": 5 }"))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/v1/providers/" + p.getId())
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"displayName\": \"Dr Renamed\", \"bufferMinutes\": 5, \"active\": false }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Dr Renamed"))
                .andExpect(jsonPath("$.bufferMinutes").value(5))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void update_unknownProvider_returns404() throws Exception {
        mvc.perform(put("/api/v1/providers/999999")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"displayName\": \"X\", \"bufferMinutes\": 0 }"))
                .andExpect(status().isNotFound());
    }

    // ---------- working hours ----------

    @Test
    void workingHours_ownerReplacesTheWholeSchedule_sorted() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);

        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(HOURS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingHours.length()").value(3))
                .andExpect(jsonPath("$.workingHours[0].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.workingHours[2].dayOfWeek").value("TUESDAY"));

        // an empty list means "not working any day"
        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"intervals\": [] }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingHours.length()").value(0));
    }

    @Test
    void workingHours_anotherStaffMemberGets403_adminCanEdit_customerGets403() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);
        User otherStaff = saveUser("other-staff@example.com", Role.STAFF);

        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(otherStaff))
                        .contentType(MediaType.APPLICATION_JSON).content(HOURS))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content(HOURS))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(HOURS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingHours.length()").value(3));
    }

    @Test
    void workingHours_rejectsAnEndBeforeTheStart_andOverlappingIntervals() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);

        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"intervals\": [ { \"dayOfWeek\": \"MONDAY\", \"startTime\": \"12:00\", \"endTime\": \"08:00\" } ] }"))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"intervals\": [ { \"dayOfWeek\": \"MONDAY\", \"startTime\": \"08:00\", \"endTime\": \"12:00\" },"
                                + " { \"dayOfWeek\": \"MONDAY\", \"startTime\": \"11:00\", \"endTime\": \"14:00\" } ] }"))
                .andExpect(status().isBadRequest());

        // the stored schedule is untouched by the rejected requests
        mvc.perform(get("/api/v1/providers/" + p.getId()))
                .andExpect(jsonPath("$.workingHours.length()").value(7));
    }

    @Test
    void workingHours_returns400_forAMissingIntervalsField() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);
        mvc.perform(put("/api/v1/providers/" + p.getId() + "/working-hours")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- days off ----------

    @Test
    void daysOff_canBeAdded_rejectedWhenDuplicated_andRemoved() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);
        String day = dateAhead(10).toString();
        String json = "{ \"date\": \"" + day + "\", \"reason\": \"Holiday\" }";

        String body = mvc.perform(post("/api/v1/providers/" + p.getId() + "/days-off")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.daysOff.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        Number dayOffId = JsonPath.read(body, "$.daysOff[0].id");

        mvc.perform(post("/api/v1/providers/" + p.getId() + "/days-off")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/v1/providers/" + p.getId() + "/days-off/" + dayOffId.longValue())
                        .header("Authorization", bearer(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daysOff.length()").value(0));

        mvc.perform(delete("/api/v1/providers/" + p.getId() + "/days-off/" + dayOffId.longValue())
                        .header("Authorization", bearer(staff)))
                .andExpect(status().isNotFound());
    }

    @Test
    void daysOff_anotherStaffMemberGets403_andABadBodyGets400() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);
        User otherStaff = saveUser("other-staff@example.com", Role.STAFF);

        mvc.perform(post("/api/v1/providers/" + p.getId() + "/days-off")
                        .header("Authorization", bearer(otherStaff))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"date\": \"" + dateAhead(10) + "\" }"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/providers/" + p.getId() + "/days-off")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- agenda ----------

    @Test
    void agenda_listsTheBookingsOfThatLocalDay_earliestFirst() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);
        ServiceOffering service = saveService("Consultation", 30);
        saveBooking(customer, p, service, slot(3, 11, 0), 30);
        saveBooking(customer, p, service, slot(3, 9, 0), 30);
        saveBooking(customer, p, service, slot(4, 9, 0), 30);

        mvc.perform(get("/api/v1/providers/" + p.getId() + "/agenda?date=" + dateAhead(3))
                        .header("Authorization", bearer(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].customerEmail").value("customer@example.com"));
        mvc.perform(get("/api/v1/providers/" + p.getId() + "/agenda?date=" + dateAhead(6))
                        .header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void agenda_isStaffOnly_404ForUnknownProvider_400WithoutDate() throws Exception {
        Provider p = saveProvider(staff, "Dr Staff", 0);

        mvc.perform(get("/api/v1/providers/" + p.getId() + "/agenda?date=" + dateAhead(3))
                        .header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/providers/" + p.getId() + "/agenda?date=" + dateAhead(3)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/providers/999999/agenda?date=" + dateAhead(3))
                        .header("Authorization", bearer(staff)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/providers/" + p.getId() + "/agenda")
                        .header("Authorization", bearer(staff)))
                .andExpect(status().isBadRequest());
    }
}
