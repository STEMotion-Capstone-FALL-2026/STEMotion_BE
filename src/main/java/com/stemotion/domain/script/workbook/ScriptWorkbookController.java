package com.stemotion.domain.script.workbook;

import com.stemotion.domain.script.workbook.WorkbookDtos.ImportResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/scripts/{projectId}/workbook")
@RequiredArgsConstructor
@Tag(name = "Script workbook", description = "Script and STEM brief as an Excel file")
@PreAuthorize("@workspaceAccess.hasProjectRole(#projectId, authentication.name, 'WRITER')")
public class ScriptWorkbookController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ScriptWorkbookService workbooks;

    @GetMapping
    @Operation(summary = "The Excel file, filled in with the current draft and STEM brief")
    public ResponseEntity<byte[]> template(@PathVariable String projectId, @AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.ok().contentType(XLSX)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("kich-ban.xlsx", StandardCharsets.UTF_8).build().toString())
            .body(workbooks.template(projectId, principal.getUsername()));
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "What the file would change, and every mistake in it; writes nothing")
    public ResponseEntity<ImportResult> preview(@PathVariable String projectId, @RequestPart("file") MultipartFile file,
                                                @AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.ok(workbooks.preview(projectId, file, principal.getUsername()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Apply the file to the draft and the STEM brief, all or nothing")
    public ResponseEntity<ImportResult> apply(@PathVariable String projectId, @RequestPart("file") MultipartFile file,
                                              @RequestParam int scriptRevision, @RequestParam(required = false) Integer briefRevision,
                                              @AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.ok(workbooks.apply(projectId, file, principal.getUsername(), scriptRevision, briefRevision));
    }
}
