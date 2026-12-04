package com.stemotion.domain.production.controller;

import com.stemotion.core.config.SecurityConfig;
import com.stemotion.core.security.*;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawRequest;
import com.stemotion.domain.production.service.PublicationWithdrawalService;
import com.stemotion.domain.production.service.PublishService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BR-NEW-E at the HTTP boundary: POST /scripts/{id}/withdraw is guarded by
 * WorkspaceAccess.canWithdrawPublication (whose rules are in PublicationWithdrawalPostgresTest).
 */
@WebMvcTest(controllers = PublishController.class, properties = "app.cors.allowed-origins=http://localhost:3000")
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class PublicationWithdrawalAccessTest {
    @MockBean com.stemotion.domain.auth.repository.UserRepository userRepository;
    @MockBean com.stemotion.core.security.AuthRateLimiter authRateLimiter;
    @Autowired MockMvc mvc;
    @MockBean PublishService publishService;
    @MockBean PublicationWithdrawalService withdrawals;
    @MockBean com.stemotion.domain.production.service.PublicationWithdrawalEffects effects;
    @MockBean JwtService jwt;
    @MockBean CustomUserDetailsService details;
    @MockBean ResourceAccessInterceptor resources;
    @MockBean(name = "workspaceAccess") WorkspaceAccess workspaceAccess;

    @BeforeEach void theWorkspaceScopePasses() throws Exception {
        when(resources.preHandle(any(), any(), any())).thenReturn(true);
    }

    @Test
    @DisplayName("BR-NEW-E: someone who may not withdraw (Writer, Producer) gets 403 and the service is not reached")
    void aRefusedCallerGets403() throws Exception {
        when(workspaceAccess.canWithdrawPublication("p", "writer")).thenReturn(false);
        mvc.perform(post("/api/v1/scripts/p/withdraw").with(user("writer"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Sai\"}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(withdrawals);
    }

    @Test
    @DisplayName("BR-NEW-E: an allowed withdrawal reaches the service with the reason and the caller; no body reaches it as null")
    void allowedWithdrawalReachesTheService() throws Exception {
        when(workspaceAccess.canWithdrawPublication("p", "reviewer")).thenReturn(true);
        mvc.perform(post("/api/v1/scripts/p/withdraw").with(user("reviewer"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Sai công thức\"}"))
            .andExpect(status().isOk());
        verify(withdrawals).withdraw(eq("p"), eq(new WithdrawRequest("Sai công thức")), eq("reviewer"));

        mvc.perform(post("/api/v1/scripts/p/withdraw").with(user("reviewer")))
            .andExpect(status().isOk());
        verify(withdrawals).withdraw(eq("p"), isNull(), eq("reviewer"));
    }

    @Test
    @DisplayName("BR-NEW-E: the withdrawal's effects follow it, and retrying them has the same guard")
    void effectsFollowTheWithdrawalUnderTheSameGuard() throws Exception {
        var effectsResult = new com.stemotion.domain.production.dto.ProductionDtos.WithdrawalEffects("p", true,
            java.util.List.of(), java.util.List.of());
        when(withdrawals.withdraw(eq("p"), any(), eq("reviewer"))).thenReturn(
            new com.stemotion.domain.production.dto.ProductionDtos.WithdrawResponse("p",
                com.stemotion.core.enums.StemEnums.VideoStatus.WITHDRAWN, java.time.LocalDateTime.now(), "Sai", java.util.List.of()));
        when(effects.apply("p")).thenReturn(effectsResult);
        when(workspaceAccess.canWithdrawPublication("p", "reviewer")).thenReturn(true);
        when(workspaceAccess.canWithdrawPublication("p", "writer")).thenReturn(false);

        mvc.perform(post("/api/v1/scripts/p/withdraw").with(user("reviewer"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Sai\"}"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.videoFilesSettled").value(true));
        mvc.perform(post("/api/v1/scripts/p/withdraw/effects").with(user("writer")))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/scripts/p/withdraw/effects").with(user("reviewer")))
            .andExpect(status().isOk());
        verify(effects, times(2)).apply("p");

        // Effects that fail do not undo the committed withdrawal.
        when(effects.apply("p")).thenThrow(new IllegalStateException("worker down"));
        mvc.perform(post("/api/v1/scripts/p/withdraw").with(user("reviewer"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Sai\"}"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.videoStatus").value("WITHDRAWN"));
    }
}
