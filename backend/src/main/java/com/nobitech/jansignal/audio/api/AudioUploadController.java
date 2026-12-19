package com.nobitech.jansignal.audio.api;

import com.nobitech.jansignal.audio.api.dto.response.AudioUploadResponse;
import com.nobitech.jansignal.audio.application.AudioUploadService;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/audio")
@ConditionalOnProperty(prefix = "jansignal.aws.s3", name = "enabled", havingValue = "true")
public class AudioUploadController {

    private final AudioUploadService audioUploadService;
    private final AuthenticatedActorResolver actorResolver;

    public AudioUploadController(
            AudioUploadService audioUploadService,
            AuthenticatedActorResolver actorResolver) {
        this.audioUploadService = audioUploadService;
        this.actorResolver = actorResolver;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AudioUploadResponse> uploadAudio(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @RequestParam("file") MultipartFile file,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        AudioUploadRecord record = audioUploadService.uploadAudio(actor, tenantId, venueId, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(AudioUploadResponse.from(record));
    }
}
