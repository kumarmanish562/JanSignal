package com.nobitech.jansignal.transcription.api;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.transcription.api.dto.request.StartTranscriptionRequest;
import com.nobitech.jansignal.transcription.api.dto.response.TranscriptionResponse;
import com.nobitech.jansignal.transcription.application.TranscriptionService;
import com.nobitech.jansignal.transcription.domain.TranscriptionJobRecord;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/transcriptions")
@ConditionalOnProperty(prefix = "jansignal.aws.transcribe", name = "enabled", havingValue = "true")
public class TranscriptionController {

    private final TranscriptionService transcriptionService;
    private final AuthenticatedActorResolver actorResolver;

    public TranscriptionController(
            TranscriptionService transcriptionService,
            AuthenticatedActorResolver actorResolver) {
        this.transcriptionService = transcriptionService;
        this.actorResolver = actorResolver;
    }

    @PostMapping
    public ResponseEntity<TranscriptionResponse> startTranscription(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @Valid @RequestBody StartTranscriptionRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        TranscriptionJobRecord record = transcriptionService.startTranscription(
                actor, tenantId, venueId, request.uploadId(), request.languageCode());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(TranscriptionResponse.from(record));
    }

    @GetMapping("/{transcriptionId}")
    public ResponseEntity<TranscriptionResponse> getTranscription(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 64) String transcriptionId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        TranscriptionJobRecord record = transcriptionService.getAndRefresh(
                actor, tenantId, venueId, transcriptionId);
        return ResponseEntity.ok(TranscriptionResponse.from(record));
    }
}
