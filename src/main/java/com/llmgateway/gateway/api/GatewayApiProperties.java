package com.llmgateway.gateway.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix ="gateway.api")
public record GatewayApiProperties (
        @DefaultValue("4MB") DataSize maxRequestSize
) {

}
