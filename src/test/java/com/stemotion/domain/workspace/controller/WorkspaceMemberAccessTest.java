package com.stemotion.domain.workspace.controller;

import com.stemotion.core.config.SecurityConfig;
import com.stemotion.core.security.*;
import com.stemotion.domain.workspace.service.WorkspaceMembershipService;
import com.stemotion.domain.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Defense round 2, package 6: the workspace's own Leader adds and removes people; an administrator
 * does not. A PATCH on a member reaches the service with the caller's identity, where the same rule
 * and the fixed role (BR-NEW-A) are checked (WorkspaceServiceTest).
 */
@WebMvcTest(controllers = WorkspaceController.class, properties = "app.cors.allowed-origins=http://localhost:3000")
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class WorkspaceMemberAccessTest {
    @org.springframework.boot.test.mock.mockito.MockBean com.stemotion.domain.auth.repository.UserRepository userRepository;
    @org.springframework.boot.test.mock.mockito.MockBean com.stemotion.core.security.AuthRateLimiter authRateLimiter;
    @Autowired MockMvc mvc;
    @MockBean WorkspaceService workspaces;
    @MockBean JwtService jwt;
    @MockBean CustomUserDetailsService details;
    @MockBean ResourceAccessInterceptor resources;
    @MockBean(name = "workspaceAccess") WorkspaceAccess workspaceAccess;

    @MockBean WorkspaceMembershipService membership;

    static final String ADD = "{\"login\":\"binh.tran@gmail.com\",\"role\":\"WRITER\"}";

    @BeforeEach void theCallerPassesTheWorkspaceScope() throws Exception {
        when(resources.preHandle(any(), any(), any())).thenReturn(true);
    }

    @Test void whoeverDoesNotLeadTheWorkspaceCannotManageItsMembers() throws Exception {
        for (var caller : java.util.List.of(user("member").roles("WRITER"), user("admin").roles("ADMIN"))) {
            mvc.perform(post("/api/v1/workspaces/ws/members").with(caller)
                .contentType(MediaType.APPLICATION_JSON).content(ADD)).andExpect(status().isForbidden());
            mvc.perform(delete("/api/v1/workspaces/ws/members/m").with(caller)).andExpect(status().isForbidden());
            mvc.perform(delete("/api/v1/workspaces/ws/members/pending/p").with(caller)).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/workspaces/ws/members/pending").with(user("member").roles("WRITER")))
            .andExpect(status().isForbidden());
        verifyNoInteractions(workspaces, membership);
    }

    @Test void theLeaderAddsRemovesAndCancels() throws Exception {
        when(workspaceAccess.leads("ws", "leader")).thenReturn(true);
        when(workspaceAccess.isLeader("ws", "leader")).thenReturn(true);
        var leader = user("leader").roles("WRITER");
        mvc.perform(post("/api/v1/workspaces/ws/members").with(leader)
            .contentType(MediaType.APPLICATION_JSON).content(ADD)).andExpect(status().isCreated());
        verify(membership).add(eq("ws"), any(), eq("leader"));
        mvc.perform(get("/api/v1/workspaces/ws/members/pending").with(leader)).andExpect(status().isOk());
        verify(membership).waitingFor("ws");
        mvc.perform(delete("/api/v1/workspaces/ws/members/pending/p").with(leader)).andExpect(status().isNoContent());
        verify(membership).cancelWaiting("ws", "p", "leader");
        mvc.perform(delete("/api/v1/workspaces/ws/members/m").with(leader)).andExpect(status().isNoContent());
        verify(workspaces).removeMember("ws", "m");
    }

    @Test void addingNeedsALoginAndAProductionRole() throws Exception {
        when(workspaceAccess.leads("ws", "leader")).thenReturn(true);
        for (String body : java.util.List.of("{\"login\":\" \",\"role\":\"WRITER\"}", "{\"login\":\"a@gmail.com\"}",
                "{\"login\":\"a@gmail.com\",\"role\":\"ADMIN\"}")) {
            mvc.perform(post("/api/v1/workspaces/ws/members").with(user("leader").roles("WRITER"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(membership);
    }

    @Test void anAdministratorSeesWhoIsStillWaiting() throws Exception {
        when(workspaceAccess.isLeader("ws", "admin")).thenReturn(true);
        mvc.perform(get("/api/v1/workspaces/ws/members/pending").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
    }

    @Test void aMemberChangeReachesTheServiceWithTheCallersIdentity() throws Exception {
        mvc.perform(patch("/api/v1/workspaces/ws/members/m").with(user("leader").roles("WRITER"))
            .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"PRODUCER\"}")).andExpect(status().isOk());
        verify(workspaces).updateMember(eq("ws"), eq("m"), any(), eq("leader"));
    }
}
