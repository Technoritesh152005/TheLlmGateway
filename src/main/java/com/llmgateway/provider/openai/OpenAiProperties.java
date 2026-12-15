package com.llmgateway.provider.openai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "provider.openai")
public record OpenAiProperties (
        @DefaultValue("https://api.openai.com/v1") @NotBlank String baseUrl,
        @DefaultValue("") String apikey,
        @DefaultValue({"gpt-", "o1", "o3", "o4", "chatgpt-"}) List<String> modelPrefixes,
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("60s") Duration responseTimeout,
        @DefaultValue("200") @Min(1) @Max(200) int maxConnections,
        @DefaultValue("5s") Duration pendingAcquireTimeout,
        @DefaultValue("4MB") DataSize maxResponseSize
) {
    public boolean isConfigured(){
        return apikey !=null && !apikey.isBlank();
    }
    @Override
    public String toString() {
        return "OpenAiProperties[baseUrl=" + baseUrl + ", apiKey=***]";
    }
}
