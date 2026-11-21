package com.llmgateway.provider;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.awt.*;

/**
 * The unified chat response (OpenAI format). Every provider adapter must return this shape, so
 * callers never need to know which company actually answered.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatCompletionResponse (
        String id,
        String object,
        long created,
        List<Choice> choice,
        Usage usage ,
        @JsonProperty("system_fingerprint") String systemFingerprint
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record choice(
            int index, ChatMessage message, @JsonProperty("finish_reason") String finishReason
    ){}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(
            @JsonProperty("prompt_tokens") int promptTokens,
            @JsonProperty("completion_tokens") int completionTokens,
            @JsonProperty("total_tokens") int totalTokens
    ){}

}
