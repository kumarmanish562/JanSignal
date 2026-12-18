package com.nobitech.jansignal.common.security;

import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiSecurityHardeningTests {

    @Test
    void dynamoDbKeyFactoryRejectsDelimiterInjectionAndOversizedIdentifiers() {
        assertThatThrownBy(() -> DynamoDbKeyFactory.announcementPk("ten#1", "ven-1", "ann-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DynamoDbKeyFactory.announcementPk("ten-1", "ven#1", "ann-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DynamoDbKeyFactory.validateId("id-".repeat(30), "id", 36))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void multilingualUnicodeContentIsPreserved() {
        AnnouncementContent hindi = new AnnouncementContent(
                "ट्रेन 12855 सूचना",
                "ट्रेन 12855 प्लेटफॉर्म 2 पर आएगी",
                "प्लेटफॉर्म 2",
                "14:30",
                "प्लेटफॉर्म 2 पर जाएं",
                AnnouncementPriority.HIGH,
                "hi",
                Map.of("trainNumber", "12855", "platform", "2"),
                Instant.now().plusSeconds(3600));

        assertThat(hindi.title()).isEqualTo("ट्रेन 12855 सूचना");
        assertThat(hindi.location()).isEqualTo("प्लेटफॉर्म 2");
        assertThat(hindi.language()).isEqualTo("hi");
    }
}
