package com.stemotion.domain.auth.service;

import com.stemotion.core.exception.ApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

/** Boundaries of the account name an Admin gives a new account (3 to 32 characters). */
class AccountNamesTest {
    @Test
    @DisplayName("an account name of 3 or of 32 characters is accepted")
    void usernamesOfThreeAndThirtyTwoCharactersAreAccepted() {
        assertThat(AccountNames.username("abc")).isEqualTo("abc");
        String longest = "a" + "b".repeat(31);
        assertThat(longest).hasSize(32);
        assertThat(AccountNames.username(longest)).isEqualTo(longest);
    }

    @Test
    @DisplayName("an account name of 2 or of 33 characters is refused")
    void usernamesOfTwoAndThirtyThreeCharactersAreRefused() {
        assertThatThrownBy(() -> AccountNames.username("ab")).isInstanceOf(ApiException.class).hasMessageContaining("3–32");
        String tooLong = "a" + "b".repeat(32);
        assertThat(tooLong).hasSize(33);
        assertThatThrownBy(() -> AccountNames.username(tooLong)).isInstanceOf(ApiException.class).hasMessageContaining("3–32");
    }
}
