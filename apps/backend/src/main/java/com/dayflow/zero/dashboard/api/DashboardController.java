package com.dayflow.zero.dashboard.api;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.dashboard.application.DashboardService;
import com.dayflow.zero.dashboard.domain.DashboardModels.DashboardOverview;
import com.dayflow.zero.dashboard.domain.DashboardModels.ProductivityMetrics;
import com.dayflow.zero.dashboard.domain.DashboardModels.TodayDashboardView;
import com.dayflow.zero.dashboard.domain.DashboardModels.UpcomingDashboardView;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/overview")
    public DashboardOverview getOverview(@RequestParam(required = false) String timezone) {
        return dashboardService.getOverview(timezone);
    }

    @GetMapping("/productivity")
    public ProductivityMetrics getProductivity(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "7d") String period,
            @RequestParam(required = false) String timezone) {
        LocalDate fromDate = from != null && !from.isBlank() ? parseDate(from, "from") : null;
        LocalDate toDate = to != null && !to.isBlank() ? parseDate(to, "to") : null;
        return dashboardService.getProductivity(fromDate, toDate, period, timezone);
    }

    @GetMapping("/today")
    public TodayDashboardView getToday(@RequestParam(required = false) String timezone) {
        return dashboardService.getToday(timezone);
    }

    @GetMapping("/upcoming")
    public UpcomingDashboardView getUpcoming(
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(required = false) String timezone) {
        return dashboardService.getUpcoming(days, timezone);
    }

    private static LocalDate parseDate(String raw, String field) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new DomainValidationException(
                    "Invalid date format",
                    "Parameter '" + field + "' must be an ISO-8601 date (YYYY-MM-DD).");
        }
    }
}
