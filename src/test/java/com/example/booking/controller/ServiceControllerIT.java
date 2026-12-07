package com.example.booking.controller;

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
class ServiceControllerIT extends IntegrationTestBase {

    private User customer;
    private User staff;

    @BeforeEach
    void setUp() {
        customer = saveUser("customer@example.com", Role.CUSTOMER);
        staff = saveUser("staff@example.com", Role.STAFF);
    }

    private static String json(String name, int minutes, long price) {
        return "{ \"name\": \"" + name + "\", \"description\": \"d\", \"durationMinutes\": " + minutes
                + ", \"priceMinor\": " + price + " }";
    }

    @Test
    void list_isPublic_andHidesInactiveServices() throws Exception {
        saveService("Active one", 30);
        ServiceOffering off = saveService("Switched off", 30);
        off.setActive(false);
        serviceRepository.save(off);

        mvc.perform(get("/api/v1/services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Active one"));
    }

    @Test
    void list_includeInactive_isIgnoredForCustomersAndAnonymous_butHonouredForStaff() throws Exception {
        saveService("Active one", 30);
        ServiceOffering off = saveService("Switched off", 30);
        off.setActive(false);
        serviceRepository.save(off);

        mvc.perform(get("/api/v1/services?includeInactive=true"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/services?includeInactive=true").header("Authorization", bearer(customer)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/services?includeInactive=true").header("Authorization", bearer(staff)))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void list_pagesAndSorts() throws Exception {
        saveService("Charlie", 30);
        saveService("Alpha", 45);
        saveService("Bravo", 60);

        mvc.perform(get("/api/v1/services?size=2&page=0"))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Alpha"))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/v1/services?sort=name,desc"))
                .andExpect(jsonPath("$.content[0].name").value("Charlie"));
        mvc.perform(get("/api/v1/services?sort=durationMinutes,desc"))
                .andExpect(jsonPath("$.content[0].name").value("Bravo"));
    }

    @Test
    void list_rejectsAnUnknownSortField() throws Exception {
        mvc.perform(get("/api/v1/services?sort=active"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/services?size=500"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void get_isPublic_andUnknownIs404() throws Exception {
        ServiceOffering s = saveService("Consultation", 30);
        mvc.perform(get("/api/v1/services/" + s.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Consultation"))
                .andExpect(jsonPath("$.durationMinutes").value(30))
                .andExpect(jsonPath("$.priceMinor").value(5000))
                .andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/api/v1/services/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void create_asStaff_returns201_activeByDefault_withLocation() throws Exception {
        String body = mvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("  Check-up  ", 20, 3000)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Check-up"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getContentAsString();
        assertThat(serviceRepository.findById(idOf(body))).isPresent();
    }

    @Test
    void create_isForbiddenForCustomers_andUnauthorizedWithoutToken() throws Exception {
        mvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content(json("X service", 30, 0)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/services")
                        .contentType(MediaType.APPLICATION_JSON).content(json("X service", 30, 0)))
                .andExpect(status().isUnauthorized());
        assertThat(serviceRepository.count()).isZero();
    }

    @Test
    void create_returns409_forADuplicateName_ignoringCase() throws Exception {
        saveService("Consultation", 30);
        mvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("CONSULTATION", 30, 100)))
                .andExpect(status().isConflict());
    }

    @Test
    void create_returns400_forInvalidFields() throws Exception {
        mvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("", 1, -5)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("validation failed"))
                .andExpect(jsonPath("$.details.length()").value(3));
    }

    @Test
    void update_changesTheFields_andRejectsAnotherServicesName() throws Exception {
        ServiceOffering a = saveService("Alpha", 30);
        saveService("Bravo", 30);

        mvc.perform(put("/api/v1/services/" + a.getId())
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("Alpha plus", 45, 7000)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alpha plus"))
                .andExpect(jsonPath("$.durationMinutes").value(45));

        mvc.perform(put("/api/v1/services/" + a.getId())
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("bravo", 45, 7000)))
                .andExpect(status().isConflict());

        // keeping its own name is fine
        mvc.perform(put("/api/v1/services/" + a.getId())
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("Alpha plus", 50, 7000)))
                .andExpect(status().isOk());
    }

    @Test
    void update_unknownService_returns404() throws Exception {
        mvc.perform(put("/api/v1/services/999999")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content(json("Whatever", 30, 0)))
                .andExpect(status().isNotFound());
    }

    @Test
    void delete_deactivatesInsteadOfRemoving() throws Exception {
        ServiceOffering s = saveService("Consultation", 30);
        mvc.perform(delete("/api/v1/services/" + s.getId()).header("Authorization", bearer(staff)))
                .andExpect(status().isNoContent());

        assertThat(serviceRepository.findById(s.getId()).orElseThrow().isActive()).isFalse();
        mvc.perform(get("/api/v1/services"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void delete_isForbiddenForCustomers_and404ForUnknown() throws Exception {
        ServiceOffering s = saveService("Consultation", 30);
        mvc.perform(delete("/api/v1/services/" + s.getId()).header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/services/999999").header("Authorization", bearer(staff)))
                .andExpect(status().isNotFound());
        assertThat(serviceRepository.findById(s.getId()).orElseThrow().isActive()).isTrue();
    }
}
