package com.nobitech.jansignal.config.aws;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AwsServicesProperties.class)
public class AwsPropertiesConfig {
}
