package com.hermeschesscoach.operations;

import com.hermeschesscoach.security.ApiRateLimiter;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

@Component
public final class QuotaMetrics implements MeterBinder {
    private final ApiRateLimiter limits;
    public QuotaMetrics(ApiRateLimiter limits) { this.limits = limits; }
    @Override public void bindTo(MeterRegistry registry) {
        FunctionCounter.builder("hermes.http.rate.rejected", limits, ApiRateLimiter::rejected).register(registry);
    }
}
