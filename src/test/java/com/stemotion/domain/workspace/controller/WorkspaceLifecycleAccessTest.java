package com.stemotion.domain.workspace.controller;

import com.stemotion.core.config.SecurityConfig;
import com.stemotion.core.enums.StemEnums.WorkspaceStatus;
import com.stemotion.core.security.*;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.ChangeWorkspaceStatusRequest;
import com.stemotion.domain.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BR-NEW-D at the HTTP boundary: a workspace cannot be deleted at all (405), and only an
 * administrator changes its status. The rules of the change itself are in WorkspaceLifecyclePostgresTest.
 */
@WebMvcTest(controllers = WorkspaceController.class, properties = "app.cors.allowed-origins=http://localhost:3000")
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class WorkspaceLifecycleAccessTest {
    @MockBean com.stemotion.domain.auth.repository.UserRepository userRepository;
    @MockBean com.stemotion.core.security.AuthRateLimiter authRateLimiter;
    @Autowired MockMvc mvc;
    @MockBean WorkspaceService workspaces;
    @MockBean com.stemotion.domain.workspace.service.WorkspaceMembershipService membership;
    @MockBean JwtService jwt;
    @MockBean CustomUserDetailsService details;
    @MockBean ResourceAccessInterceptor resources;
    @MockBean(name = "workspaceAccess") WorkspaceAccess workspaceAccess;

    @BeforeEach void theWorkspaceScopePasses() throws Exception {
        when(resources.preHandle(any(), any(), any())).thenReturn(true);
    }

    @Test
    @DisplayName("BR-NEW-D: DELETE /workspaces/{id} no longer exists, even for an administrator (405)")
    void deletingAWorkspaceIs405() throws Exception {
        mvc.perform(delete("/api/v1/workspaces/ws").with(user("admin").roles("ADMIN")))
            .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(workspaces);
    }

    @ParameterizedTest @ValueSource(strings = {"WRITER", "REVIEWER", "PRODUCER"})
    @DisplayName("BR-NEW-D: only an administrator changes a workspace's status; a leader gets 403")
    void onlyAnAdministratorChangesTheStatus(String role) throws Exception {
        mvc.perform(patch("/api/v1/workspaces/ws/status").with(user("leader").roles(role))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ARCHIVED\",\"reason\":\"Hết học kỳ\"}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(workspaces);
    }

    @Test
    @DisplayName("BR-NEW-D: an administrator's change reaches the service with their identity; a missing status is 400")
    void anAdministratorChangesTheStatus() throws Exception {
        mvc.perform(patch("/api/v1/workspaces/ws/status").with(user("admin").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\",\"reason\":\"Hết học kỳ\"}"))
            .andExpect(status().isOk());
        verify(workspaces).changeStatus(eq("ws"), eq(new ChangeWorkspaceStatusRequest(WorkspaceStatus.INACTIVE, "Hết học kỳ")), eq("admin"));

        mvc.perform(patch("/api/v1/workspaces/ws/status").with(user("admin").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/workspaces/ws/status").with(user("admin").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELETED\",\"reason\":\"x\"}"))
            .andExpect(status().isBadRequest());
        verifyNoMoreInteractions(workspaces);
    }
}
