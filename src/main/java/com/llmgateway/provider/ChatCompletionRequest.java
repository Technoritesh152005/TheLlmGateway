package com.llmgateway.provider;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

//it receives data from clients and based on these it sends to llm
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatCompletionRequest (
        @NotBlank @Size(max = 128) String model,
        // 1 to 500 messages; each message is validated too (@Valid).
        @NotEmpty @Size(max = 500) List<@Valid ChatMessage> messages,
        @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
        @JsonProperty("top_p") @DecimalMin("0.0") @DecimalMax("1.0") Double topP,
        // Only one answer per request is supported.
        @Min(1) @Max(1) Integer n,
        // Streaming is added in task 1.6; for now the API rejects stream=true.
        Boolean stream,
        // OpenAI allows "stop" as a single string or a list; accept both.
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) @Size(max = 4)
        List<String> stop,
        @JsonProperty("max_tokens") @Min(1) Integer maxTokens,
        @JsonProperty("max_completion_tokens") @Min(1) Integer maxCompletionTokens,
        @JsonProperty("presence_penalty") @DecimalMin("-2.0") @DecimalMax("2.0")
        Double presencePenalty,
        @JsonProperty("frequency_penalty") @DecimalMin("-2.0") @DecimalMax("2.0")
        Double frequencyPenalty,
        Integer seed,
        @Size(max = 256) String user
){
        public ChatCompletionRequest withModel(String newModel) {
                return new ChatCompletionRequest(
                        newModel, messages, temperature, topP, n, stream, stop, maxTokens, maxCompletionTokens,
                        presencePenalty, frequencyPenalty, seed, user);
        }
        /** Copy of this request with different messages. */
        public ChatCompletionRequest withMessages(List<ChatMessage> newMessages) {
                return new ChatCompletionRequest(
                        model, newMessages, temperature, topP, n, stream, stop, maxTokens, maxCompletionTokens,
                        presencePenalty, frequencyPenalty, seed, user);
        }
}
