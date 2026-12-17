package com.cituccs.studyflow.DTO;

public class PushDeliverySummary {

    private final int attempted;
    private final int delivered;
    private final int failed;
    private final int removedStale;
    private final boolean pushEnabled;

    public PushDeliverySummary(int attempted, int delivered, int failed, int removedStale, boolean pushEnabled) {
        this.attempted = attempted;
        this.delivered = delivered;
        this.failed = failed;
        this.removedStale = removedStale;
        this.pushEnabled = pushEnabled;
    }

    public static PushDeliverySummary disabled() {
        return new PushDeliverySummary(0, 0, 0, 0, false);
    }

    public int getAttempted() {
        return attempted;
    }

    public int getDelivered() {
        return delivered;
    }

    public int getFailed() {
        return failed;
    }

    public int getRemovedStale() {
        return removedStale;
    }

    public boolean isPushEnabled() {
        return pushEnabled;
    }

    public boolean hasAnyDelivery() {
        return delivered > 0;
    }
}
