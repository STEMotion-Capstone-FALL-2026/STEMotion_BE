package com.stemotion.domain.ai.controller;

import com.stemotion.domain.ai.dto.AiDtos.AiActionResponse;
import com.stemotion.domain.ai.dto.AiDtos.GenerateScriptRequest;
import com.stemotion.domain.ai.dto.AiDtos.ScriptActionRequest;
import com.stemotion.domain.ai.service.AiScriptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
@Tag(name = "AI Script Intelligence", description = "Service-backed drafting and analysis, human-in-the-loop")
public class AiController {

    private final AiScriptService aiScriptService;
    private final com.stemotion.domain.ai.service.AiRequestLogService requestLog;
    @Autowired(required=false)
    private com.stemotion.domain.ai.service.StemGroundedAiService groundedAi;

    @PutMapping("/requests/{requestId}/decision")
    @Operation(summary = "Accept or ignore an owned AI suggestion (does not save script content)")
    public ResponseEntity<Map<String,Object>> decision(@PathVariable String requestId,
        @Valid @RequestBody com.stemotion.domain.ai.dto.AiDtos.AiDecisionRequest request,
        @AuthenticationPrincipal org.springframework.security.core.userdetails.UserDetails principal) {
        if(groundedAi!=null)groundedAi.checkDecision(requestId,principal.getUsername(),request.grounding());
        return ResponseEntity.ok(Map.of("requestId",requestId,"decision",requestLog.decide(requestId,request.decision(),principal.getUsername())));
    }

    @GetMapping("/health")
    @Operation(summary = "Whether an AI key is configured on this environment")
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of("configured", aiScriptService.isConfigured()));
    }

    @PostMapping("/script/generate")
    @Operation(summary = "Draft a full STEM script from a topic")
    public ResponseEntity<AiActionResponse> generate(@Valid @RequestBody GenerateScriptRequest request) {
        if(request.stemContext()!=null)throw com.stemotion.core.exception.ApiException.badRequest("Client grounding is not accepted; use the project grounded route");
        return ResponseEntity.ok(aiScriptService.generateScript(request));
    }

    @PostMapping("/script/approaches")
    @Operation(summary = "Suggest three different ways to lead a video through one lesson")
    public ResponseEntity<AiActionResponse> approaches(
        @Valid @RequestBody com.stemotion.domain.ai.dto.AiDtos.ApproachRequest request) {
        return ResponseEntity.ok(aiScriptService.suggestApproaches(request));
    }

    @PostMapping("/curriculum/knowledge")
    @Operation(summary = "Name the curriculum knowledge behind a product, for the writer to look up")
    public ResponseEntity<java.util.List<com.stemotion.domain.ai.dto.AiDtos.KnowledgeSuggestion>> knowledge(
        @Valid @RequestBody com.stemotion.domain.ai.dto.AiDtos.KnowledgeRequest request) {
        return ResponseEntity.ok(aiScriptService.suggestKnowledge(request.phrase()));
    }

    @PostMapping("/script/action")
    @Operation(summary = "Run resegment, grade, extract or terms over a script")
    public ResponseEntity<AiActionResponse> action(@Valid @RequestBody ScriptActionRequest request) {
        if(request.stemContext()!=null)throw com.stemotion.core.exception.ApiException.badRequest("Client grounding is not accepted; use the project grounded route");
        return ResponseEntity.ok(aiScriptService.runAction(request));
    }
}
