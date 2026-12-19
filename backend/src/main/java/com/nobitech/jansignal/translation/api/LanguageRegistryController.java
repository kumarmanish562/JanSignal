package com.nobitech.jansignal.translation.api;

import com.nobitech.jansignal.translation.domain.LanguageDefinition;
import com.nobitech.jansignal.translation.domain.LanguageRegistry;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/public/languages")
public class LanguageRegistryController {

    @GetMapping
    public ResponseEntity<List<LanguageDefinition>> listSupportedLanguages() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(LanguageRegistry.all());
    }
}
