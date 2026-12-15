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
        limiter.check("ip:a");
        limiter.check("ip:a");
        assertThatThrownBy(() -> limiter.check("ip:a"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(429));
        limiter.check("ip:b");
    }
}
