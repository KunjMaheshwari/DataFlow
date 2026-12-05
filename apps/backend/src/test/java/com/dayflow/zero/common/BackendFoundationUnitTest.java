package com.dayflow.zero.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.system.domain.SettingKey;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BackendFoundationUnitTest {

    @Test
    void shouldValidateSettingKeyDomainInvariants() {
        assertThat(new SettingKey("ui.theme").value()).isEqualTo("ui.theme");
        assertThat(new SettingKey("backup_retention-days.v1").value()).isEqualTo("backup_retention-days.v1");

        assertThatThrownBy(() -> new SettingKey(""))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new SettingKey("ui.theme; DROP TABLE app_settings;--"))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new SettingKey("a".repeat(129)))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void shouldEnforcePaginationBoundsAndSortAllowlist() {
        Pagination.PageRequest req = Pagination.PageRequest.of(1, 20, "createdAt", "desc");
        assertThat(req.offset()).isEqualTo(20);
        assertThat(req.direction()).isEqualTo(Pagination.SortDirection.DESC);

        Pagination.SortAllowlist allowlist = new Pagination.SortAllowlist(
                Map.of("createdAt", "created_at", "title", "title"),
                "createdAt");
        assertThat(allowlist.resolveOrderByClause(req)).isEqualTo("created_at DESC");

        // Reject SQL injection / non-allowlisted sort columns
        Pagination.PageRequest badSort = Pagination.PageRequest.of(0, 10, "created_at; DROP TABLE tasks", "asc");
        assertThatThrownBy(() -> allowlist.resolveOrderByClause(badSort))
                .isInstanceOf(DomainValidationException.class);

        // Reject negative page or excessive size
        assertThatThrownBy(() -> Pagination.PageRequest.of(-1, 10, null, null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> Pagination.PageRequest.of(0, Pagination.MAX_SIZE + 1, null, null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> Pagination.PageRequest.of(0, 10, null, "sideways"))
                .isInstanceOf(DomainValidationException.class);

        Pagination.PageResponse<String> response = Pagination.PageResponse.of(List.of("a", "b"), req, 45);
        assertThat(response.page().totalPages()).isEqualTo(3);
        assertThat(response.page().hasNext()).isTrue();
        assertThat(response.page().hasPrevious()).isTrue();
    }

    @Test
    void shouldGenerateAndValidateEntityIdsAndCorrelationIds() {
        String id = TimeAndIdConfiguration.newEntityId();
        assertThat(id).hasSize(36);
        TimeAndIdConfiguration.requireValidId(id, "id");

        assertThatThrownBy(() -> TimeAndIdConfiguration.requireValidId("../etc/passwd", "id"))
                .isInstanceOf(DomainValidationException.class);

        assertThat(CorrelationIdFilter.isValidRequestId("req-123.abc_9")).isTrue();
        assertThat(CorrelationIdFilter.isValidRequestId("bad\r\nheader")).isFalse();
        assertThat(CorrelationIdFilter.isValidRequestId("x".repeat(65))).isFalse();
    }
}
