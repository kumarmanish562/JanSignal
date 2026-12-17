package com.nobitech.jansignal;

import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(FoundationIntegrationTests.ProbeController.class)
class FoundationIntegrationTests {
    @Autowired
    MockMvc mvc;

    @Test
    void healthIsPublicAndOperatorRoutesRequireAuthentication() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/test-foundation/not-found")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser
    void mapsNotFoundAndConflictToProblemDetails() throws Exception {
        mvc.perform(get("/test-foundation/not-found"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.status").value(404));
        mvc.perform(get("/test-foundation/conflict"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @WithMockUser
    void mapsValidationAndMalformedBodyToSafeProblemDetails() throws Exception {
        mvc.perform(post("/test-foundation/validate")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors.name").exists());
        mvc.perform(post("/test-foundation/validate")
                .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Malformed request"));
    }

    @RestController
    static class ProbeController {
        @GetMapping("/test-foundation/not-found")
        String missing() {
            throw new ResourceNotFoundException("No such item");
        }

        @GetMapping("/test-foundation/conflict")
        String conflict() {
            throw new BusinessConflictException("Cannot apply");
        }

        @PostMapping("/test-foundation/validate")
        String validate(@Valid @RequestBody ProbeRequest body) {
            return body.name();
        }
    }

    record ProbeRequest(@NotBlank String name) {
    }
}
