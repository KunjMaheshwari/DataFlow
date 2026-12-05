package com.dayflow.zero.inbox.domain;

public record InboxOverview(
        long total,
        long awaitingReview,
        long processing,
        long processed,
        long needsOcr,
        long failed,
        long archived
) {}
