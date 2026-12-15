package com.stemotion.domain.workspace.dto;

import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import com.stemotion.domain.workspace.entity.WorkspaceRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public final class WorkspaceApplicationDtos {
    private WorkspaceApplicationDtos() {}

    public record ApplicantMember(
        @NotBlank(message = "Vui lòng nhập họ tên.") @Size(max = 120, message = "Họ tên tối đa 120 ký tự.") String fullName,
        @NotBlank(message = "Vui lòng nhập Gmail.") @Size(max = 254, message = "Gmail quá dài.") String email,
        @NotNull(message = "Vui lòng chọn vai.") WorkspaceRole role
    ) {}

    /** The public form. {@code members} are the people besides the contact; {@code website} is a honeypot. */
    public record SubmitApplication(
        @NotBlank(message = "Vui lòng nhập tên trường hoặc tổ chức.") @Size(max = 200, message = "Tên tổ chức tối đa 200 ký tự.") String organizationName,
        @NotBlank(message = "Vui lòng nhập tên tổ.") @Size(max = 120, message = "Tên tổ tối đa 120 ký tự.") String teamName,
        @NotBlank(message = "Vui lòng nhập họ tên người đại diện.") @Size(max = 120, message = "Họ tên tối đa 120 ký tự.") String contactName,
        @NotBlank(message = "Vui lòng nhập Gmail người đại diện.") @Size(max = 254, message = "Gmail quá dài.") String contactEmail,
        @NotBlank(message = "Vui lòng nhập số điện thoại.") @Pattern(regexp = "^[0-9 +]{8,20}$", message = "Số điện thoại chỉ gồm chữ số, dấu cách và dấu +.") String contactPhone,
        @NotNull(message = "Vui lòng chọn vai của người đại diện.") WorkspaceRole contactRole,
        @NotBlank(message = "Vui lòng cho biết mục đích sử dụng.") @Size(max = 1000, message = "Mục đích sử dụng tối đa 1000 ký tự.") String purpose,
        @NotNull(message = "Vui lòng thêm thành viên.") @Size(min = 2, max = 14, message = "Đội cần từ 3 đến 15 người, tính cả người đại diện.") List<@NotNull(message = "Thông tin thành viên bị trống.") @Valid ApplicantMember> members,
        String website
    ) {}

    public record ApplicationSummary(String id, String organizationName, String teamName, String contactName,
                                     String contactEmail, WorkspaceApplication.Status status, int people,
                                     LocalDateTime createdAt) {}

    /**
     * {@code whitelist} is NONE, ACTIVE or REVOKED; {@code userId} is set once the person has signed in.
     * {@code account} says whether that account can join a workspace: NONE (not signed in yet), READY,
     * INACTIVE (locked) or ADMIN (a system administrator, never a workspace member).
     */
    public record MemberState(String fullName, String email, WorkspaceRole role, boolean contact,
                              String whitelist, String userId, String account) {}

    public record ApplicationDetail(String id, String organizationName, String teamName, String contactName,
                                    String contactEmail, String contactPhone, String purpose,
                                    WorkspaceApplication.Status status, String rejectReason, String reviewedBy,
                                    LocalDateTime reviewedAt, String workspaceId, long version,
                                    LocalDateTime createdAt, List<MemberState> members) {}

    public record ApproveApplication(@NotNull(message = "version is required") Long version) {}

    public record RejectApplication(
        @NotNull(message = "version is required") Long version,
        @NotBlank(message = "Vui lòng nhập lý do từ chối.") @Size(max = 500, message = "Lý do tối đa 500 ký tự.") String reason
    ) {}
}
