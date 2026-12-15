package com.llmgateway.provider.compatible;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Validated
@ConfigurationProperties(prefix = "provider")
public record CompatibleProvidersProperties (

        @DefaultValue Map<String , @Valid Settings> compatible
){


    public record Settings(
            @NotBlank String baseUrl,
            @DefaultValue("") String apiKey,
            @DefaultValue List<String> modelPrefixes,
            @DefaultValue("3s") Duration connectTimeout,
            @DefaultValue("60s") Duration responseTimeout,
            @DefaultValue("100") @Min(1) int maxConnections,
            @DefaultValue("5s") Duration pendingAcquireTimeout,
            @DefaultValue("4MB") DataSize maxResponseSize
    ){
    public boolean isConfigured(){
        return apiKey!= null && !apiKey.isBlank();
    }

    @Override
        public String toString(){
        return "Settings[baseUrl=" + baseUrl + ", apiKey=***]";
    }

        public List<String> apiKeys() {
            if (!isConfigured()) {
                return List.of();
            }
            return java.util.Arrays.stream(apiKey.split(",")).map(String::strip).filter(k -> !k.isEmpty()).toList();
        }


    }



}
