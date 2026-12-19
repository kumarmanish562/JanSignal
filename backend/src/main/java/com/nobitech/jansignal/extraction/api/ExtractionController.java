package com.nobitech.jansignal.extraction.api;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.extraction.api.dto.request.ExtractionRequest;
import com.nobitech.jansignal.extraction.api.dto.response.ExtractionResponse;
import com.nobitech.jansignal.extraction.application.BedrockExtractionService;
import com.nobitech.jansignal.extraction.domain.ExtractionResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/extractions")
@ConditionalOnProperty(prefix = "jansignal.aws.bedrock", name = "enabled", havingValue = "true")
public class ExtractionController {

    private final BedrockExtractionService extractionService;
    private final AuthenticatedActorResolver actorResolver;

    public ExtractionController(
            BedrockExtractionService extractionService,
            AuthenticatedActorResolver actorResolver) {
        this.extractionService = extractionService;
        this.actorResolver = actorResolver;
    }

    @PostMapping
    public ResponseEntity<ExtractionResponse> extract(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @Valid @RequestBody ExtractionRequest request,
            Authentication authentication) {
        boolean hasTr = request.hasTranscriptionId();
        boolean hasText = request.hasText();
        if (hasTr == hasText) {
            throw new IllegalArgumentException("Provide exactly one of 'transcriptionId' or 'text'.");
        }
        ActorIdentity actor = actorResolver.resolve(authentication);
        ExtractionResult result = hasTr
                ? extractionService.extractFromTranscription(actor, tenantId, venueId, request.domain(), request.transcriptionId())
                : extractionService.extractFromText(actor, tenantId, venueId, request.domain(), request.text());
        return ResponseEntity.ok(ExtractionResponse.from(result));
    }
}
