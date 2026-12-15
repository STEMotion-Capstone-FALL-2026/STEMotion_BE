package com.stemotion.core.security;

import com.stemotion.core.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicFormRateLimiterTest {
    @Test void refusesBeyondTheHourlyCapPerKey() {
        var limiter = new PublicFormRateLimiter();
        ReflectionTestUtils.setField(limiter, "maxPerHour", 2);
        limiter.record("ip:a");
        limiter.record("ip:a");
        assertThatThrownBy(() -> limiter.check("ip:a"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(429));
        limiter.check("ip:b");
    }

    /** Checking does not count: only applications actually stored use up the hour. */
    @Test void onlyRecordedApplicationsCount() {
        var limiter = new PublicFormRateLimiter();
        ReflectionTestUtils.setField(limiter, "maxPerHour", 2);
        for (int i = 0; i < 5; i++) limiter.check("ip:a");
        limiter.record("ip:a");
        limiter.check("ip:a");
        limiter.record("ip:a");
        assertThatThrownBy(() -> limiter.check("ip:a")).isInstanceOf(ApiException.class);
    }
}
