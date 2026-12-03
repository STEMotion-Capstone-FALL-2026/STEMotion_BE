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
}
