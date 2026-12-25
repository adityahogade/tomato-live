package com.tomatolive.support.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(SupportAiProperties.class)
public class SupportAiConfiguration {
}
