package com.dayflow.zero.dashboard.api;

import com.dayflow.zero.dashboard.application.AnalyticsService;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.AnalyticsOverview;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.DailyAnalytics;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.MonthlyAnalytics;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.ProductivityInsights;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.WeeklyAnalytics;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/overview")
    public AnalyticsOverview overview(@RequestParam(required = false) String timezone) {
        return analyticsService.getOverview(timezone);
    }

    @GetMapping("/daily")
    public DailyAnalytics daily(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String timezone) {
        return analyticsService.getDaily(date, timezone);
    }

    @GetMapping("/weekly")
    public WeeklyAnalytics weekly(
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String timezone) {
        return analyticsService.getWeekly(endDate, timezone);
    }

    @GetMapping("/monthly")
    public MonthlyAnalytics monthly(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String timezone) {
        return analyticsService.getMonthly(month, timezone);
    }

    @GetMapping("/insights")
    public ProductivityInsights insights(@RequestParam(required = false) String timezone) {
        return analyticsService.getInsights(timezone);
    }
}
