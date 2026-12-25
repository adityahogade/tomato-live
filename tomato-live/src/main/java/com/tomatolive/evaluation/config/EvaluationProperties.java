package com.tomatolive.evaluation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.evaluation")
public record EvaluationProperties(@DefaultValue("false") boolean enabled) {
}
