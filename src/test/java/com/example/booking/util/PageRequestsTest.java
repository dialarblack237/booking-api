package com.example.booking.util;

import com.example.booking.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageRequestsTest {

    private static final Set<String> ALLOWED = Set.of("title", "author");
    private static final Sort DEFAULT = Sort.by("title");

    private static Pageable build(int page, int size, String sort) {
        return PageRequests.of(page, size, sort, ALLOWED, DEFAULT);
    }

    @Test
    void usesDefaultSortAndAddsIdTieBreaker() {
        Pageable p = build(2, 10, null);
        assertThat(p.getPageNumber()).isEqualTo(2);
        assertThat(p.getPageSize()).isEqualTo(10);
        assertThat(p.getSort().getOrderFor("title").getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(p.getSort().getOrderFor("id")).isNotNull();
    }

    @Test
    void parsesFieldAndDirection() {
        assertThat(build(0, 5, "author,desc").getSort().getOrderFor("author").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(build(0, 5, "author").getSort().getOrderFor("author").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        assertThat(build(0, 5, " title , DESC ").getSort().getOrderFor("title").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void blankSortFallsBackToDefault() {
        assertThat(build(0, 5, "  ").getSort().getOrderFor("title")).isNotNull();
    }

    @Test
    void rejectsFieldsOutsideTheWhitelist() {
        assertThatThrownBy(() -> build(0, 5, "password,asc"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("cannot sort by 'password'");
    }

    @Test
    void rejectsBadDirection() {
        assertThatThrownBy(() -> build(0, 5, "title,sideways"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("asc or desc");
    }

    @Test
    void rejectsOutOfRangePageAndSize() {
        assertThatThrownBy(() -> build(-1, 5, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> build(0, 0, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> build(0, 101, null)).isInstanceOf(BadRequestException.class);
        assertThat(build(0, 100, null).getPageSize()).isEqualTo(100);
    }
}
