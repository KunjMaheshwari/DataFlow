package com.dayflow.zero.search.api;

import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.search.application.GlobalSearchService;
import com.dayflow.zero.search.domain.SearchModels.RecentSearchItem;
import com.dayflow.zero.search.domain.SearchModels.ReindexSummary;
import com.dayflow.zero.search.domain.SearchModels.SearchResponse;
import com.dayflow.zero.search.domain.SearchModels.SearchSuggestionsResponse;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/search")
public class GlobalSearchController {

    private final GlobalSearchService service;

    public GlobalSearchController(GlobalSearchService service) {
        this.service = service;
    }

    @GetMapping
    public SearchResponse search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String types,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "relevance") String sort,
            @RequestParam(defaultValue = "true") boolean recordRecent) {
        return service.search(
                q, types, category, status, from, to, includeArchived, sort,
                Pagination.PageRequest.of(page, size, null, "desc"),
                recordRecent);
    }

    @GetMapping("/recent")
    public List<RecentSearchItem> listRecentSearches() {
        return service.listRecentQueries();
    }

    @DeleteMapping("/recent")
    public ResponseEntity<Void> clearRecentSearches() {
        service.clearRecentQueries();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/suggestions")
    public SearchSuggestionsResponse getSuggestions() {
        return service.getSuggestions();
    }

    @PostMapping("/reindex")
    public ReindexSummary reindex() {
        return service.reconcileAll();
    }
}
