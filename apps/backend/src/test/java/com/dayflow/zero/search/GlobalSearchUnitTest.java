package com.dayflow.zero.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.search.domain.SearchModels;
import com.dayflow.zero.search.domain.SearchModels.SearchEntityType;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GlobalSearchUnitTest {

    @Test
    void shouldNormalizeQueriesAndBuildSafeFtsExpressions() {
        assertThat(SearchModels.normalizeQuery("  electricity   bill \n\t ")).isEqualTo("electricity bill");
        assertThat(SearchModels.normalizeQuery("a".repeat(300))).hasSize(SearchModels.MAX_QUERY_LENGTH);

        // Special characters, quotes, FTS boolean operators, and Unicode must be safely quoted
        assertThat(SearchModels.buildSafeFtsMatch("tax:2026 (OR) \"bill\" -due"))
                .isEqualTo("\"tax:2026\"* \"(OR)\"* \"bill\"* \"-due\"*");
        assertThat(SearchModels.buildSafeFtsMatch("बिजली café")).isEqualTo("\"बिजली\"* \"café\"*");
        assertThat(SearchModels.buildSafeFtsMatch("   ")).isNull();
        assertThat(SearchModels.buildSafeFtsMatch("\"\" ***")).isNull();
    }

    @Test
    void shouldExpandGroupEntityTypesAndRejectUnknownTypes() {
        Set<SearchEntityType> pa = SearchEntityType.parseTypes("PERSONAL_ADMIN");
        assertThat(pa).containsExactlyInAnyOrder(
                SearchEntityType.BILL,
                SearchEntityType.SUBSCRIPTION,
                SearchEntityType.INSURANCE,
                SearchEntityType.WARRANTY,
                SearchEntityType.EXPIRING_DOCUMENT);

        Set<SearchEntityType> mixed = SearchEntityType.parseTypes("tasks,documents,REMINDER");
        assertThat(mixed).containsExactlyInAnyOrder(
                SearchEntityType.TASK, SearchEntityType.DOCUMENT, SearchEntityType.REMINDER);

        assertThatThrownBy(() -> SearchEntityType.parseTypes("NON_EXISTENT_TYPE"))
                .isInstanceOf(DomainValidationException.class);
    }
}
