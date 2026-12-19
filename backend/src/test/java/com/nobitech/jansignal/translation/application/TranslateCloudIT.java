package com.nobitech.jansignal.translation.application;

import com.nobitech.jansignal.config.aws.AwsCredentialsConfig;
import com.nobitech.jansignal.config.aws.AwsPropertiesConfig;
import com.nobitech.jansignal.config.aws.AwsServiceClientsConfig;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.services.translate.TranslateClient;
import software.amazon.awssdk.services.translate.model.TranslateTextRequest;
import software.amazon.awssdk.services.translate.model.TranslateTextResponse;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("translate-cloud")
@EnabledIfSystemProperty(named = "jansignal.translate.it.enabled", matches = "true")
@SpringBootTest(classes = {AwsPropertiesConfig.class, AwsCredentialsConfig.class, AwsServiceClientsConfig.class})
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.aws.translate.enabled=true",
        "jansignal.dynamodb.enabled=false"
})
class TranslateCloudIT {

    @Autowired private TranslateClient translateClient;

    @Test
    void translatesEnglishRailwayNoticeToHindi() {
        TranslateTextResponse res = translateClient.translateText(TranslateTextRequest.builder()
                .text("Train 12855 will now arrive at Platform 4.")
                .sourceLanguageCode("en")
                .targetLanguageCode("hi")
                .build());
        assertThat(res.sourceLanguageCode()).isEqualTo("en");
        assertThat(res.targetLanguageCode()).isEqualTo("hi");
        assertThat(res.translatedText()).isNotBlank().contains("12855").contains("4");
    }
}
