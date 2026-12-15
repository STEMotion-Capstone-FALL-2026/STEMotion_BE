package com.stemotion.domain.workspace.controller;

import com.stemotion.core.config.SecurityConfig;
import com.stemotion.core.security.*;
import com.stemotion.domain.workspace.service.WorkspaceApplicationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {PublicWorkspaceApplicationController.class, WorkspaceApplicationAdminController.class},
    properties = "app.cors.allowed-origins=http://localhost:3000")
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class WorkspaceApplicationAccessTest {
    @MockBean com.stemotion.domain.auth.repository.UserRepository userRepository;
    @MockBean AuthRateLimiter authRateLimiter;
    @MockBean PublicFormRateLimiter formLimiter;
    @MockBean WorkspaceApplicationService applications;
    @MockBean JwtService jwt;
    @MockBean CustomUserDetailsService details;
    @MockBean ResourceAccessInterceptor resources;
    @MockBean(name = "workspaceAccess") WorkspaceAccess workspaceAccess;
    @Autowired MockMvc mvc;

    static final String FORM = """
        {"organizationName":"THPT Nguyễn Du","teamName":"Tổ KHTN","contactName":"Nguyễn Thị Lan",
         "contactEmail":"lan.nguyen@gmail.com","contactPhone":"0901 234 567","contactRole":"WRITER",
         "purpose":"Video bài giảng","members":[
           {"fullName":"Trần Văn Bình","email":"binh.tran@gmail.com","role":"REVIEWER"},
           {"fullName":"Lê Minh Châu","email":"chau.le@gmail.com","role":"PRODUCER"}]}""";

    @BeforeEach void theWorkspaceScopePasses() throws Exception {
        when(resources.preHandle(any(), any(), any())).thenReturn(true);
    }

    @Test void anyoneSendsAnApplicationAndTheLimitIsCheckedFirst() throws Exception {
        when(applications.submit(any())).thenReturn(true);
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(FORM))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.status").value("RECEIVED"));
        var order = inOrder(formLimiter, applications);
        order.verify(formLimiter).check(startsWith("ip:"));
        order.verify(applications).submit(any());
        order.verify(formLimiter).record(startsWith("ip:"));
    }

    /** A refused or silently dropped application must not use up the site-wide hourly cap. */
    @Test void onlyAStoredApplicationUsesTheHourlyCap() throws Exception {
        when(applications.submit(any()))
            .thenThrow(new com.stemotion.core.exception.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "x"))
            .thenReturn(false);
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(FORM))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(FORM))
            .andExpect(status().isAccepted());
        verify(formLimiter, never()).record(any());
    }

    @Test void aNameOneCharacterTooLongIs400InVietnamese() throws Exception {
        String longName = FORM.replace("Trần Văn Bình", "Ễ".repeat(121));
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(longName))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Họ tên tối đa 120 ký tự.")));
        verifyNoInteractions(applications);
    }

    @Test void aNullMemberIs400NotAServerError() throws Exception {
        String withNull = FORM.replace("\"members\":[", "\"members\":[null,");
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(withNull))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Thông tin thành viên bị trống.")));
        verifyNoInteractions(applications);
    }

    /** The largest real form is about 15 KB; anything far beyond is refused before it is parsed. */
    @Test void anOversizedFormIs413BeforeParsing() throws Exception {
        String huge = FORM.replace("Video bài giảng", "x".repeat(70_000));
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(huge))
            .andExpect(status().isPayloadTooLarge())
            .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
        verifyNoInteractions(applications, formLimiter);
    }

    @Test void aFullSizeFormStillPasses() throws Exception {
        when(applications.submit(any())).thenReturn(true);
        String members = java.util.stream.IntStream.range(0, 14)
            .mapToObj(i -> "{\"fullName\":\"" + "Ễ".repeat(120) + "\",\"email\":\"" + "a".repeat(230) + i + "@gmail.com\",\"role\":\"PRODUCER\"}")
            .collect(java.util.stream.Collectors.joining(","));
        String full = FORM.replace("Video bài giảng", "Ễ".repeat(1000))
            .replaceAll("(?s)\"members\":\\[.*]", "\"members\":[" + members + "]");
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON).content(full))
            .andExpect(status().isAccepted());
    }

    @Test void anIncompleteFormIs400() throws Exception {
        mvc.perform(post("/api/v1/public/workspace-applications").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationName\":\"x\"}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(applications);
    }

    @Test void reviewingNeedsSignIn() throws Exception {
        mvc.perform(get("/api/v1/admin/workspace-applications")).andExpect(status().isUnauthorized());
        verifyNoInteractions(applications);
    }

    @Test void reviewingNeedsAnAdministrator() throws Exception {
        mvc.perform(get("/api/v1/admin/workspace-applications").with(user("u1").roles("USER")))
            .andExpect(status().isForbidden());
        verifyNoInteractions(applications);
    }

    @Test void anAdministratorListsApplications() throws Exception {
        mvc.perform(get("/api/v1/admin/workspace-applications").with(user("a1").roles("ADMIN")))
            .andExpect(status().isOk());
        verify(applications).list(null);
    }

    @Test void onlyAnAdministratorApprovesOrRefuses() throws Exception {
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/approve").with(user("u1").roles("USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/reject").with(user("u1").roles("USER"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"reason\":\"x\"}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(applications);
    }

    @Test void anAdministratorApprovesAndRefusesAsThemselves() throws Exception {
        mvc.perform(get("/api/v1/admin/workspace-applications/a1").with(user("admin-1").roles("ADMIN")))
            .andExpect(status().isOk());
        verify(applications).detail("a1");
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/approve").with(user("admin-1").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":4}"))
            .andExpect(status().isOk());
        verify(applications).approve("a1", 4L, "admin-1");
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/reject").with(user("admin-1").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":4,\"reason\":\"Thiếu thông tin\"}"))
            .andExpect(status().isOk());
        verify(applications).reject(eq("a1"), eq(new com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.RejectApplication(4L, "Thiếu thông tin")), eq("admin-1"));
    }

    @Test void refusingWithoutAReasonIs400() throws Exception {
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/reject").with(user("admin-1").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":4,\"reason\":\"  \"}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(applications);
    }

    @Test void onlyAnAdministratorCreatesTheWorkspace() throws Exception {
        String body = "{\"name\":\"Tổ KHTN\",\"leaderUserId\":\"u-lan\",\"leaderRole\":\"WRITER\",\"members\":[]}";
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/workspace").with(user("u1").roles("USER"))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        verifyNoInteractions(applications);
        mvc.perform(post("/api/v1/admin/workspace-applications/a1/workspace").with(user("admin-1").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
        verify(applications).createWorkspace(eq("a1"), any(), eq("admin-1"));
    }
}
