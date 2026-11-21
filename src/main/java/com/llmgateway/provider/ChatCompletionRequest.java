package com.llmgateway.provider;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

//it receives data from clients and based on these it sends to llm
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatCompletionRequest (
        @NotBlank @Size(max = 128) String model,
        @NotEmpty @Size(max = 500) List< @Valid ChatMessage>messages,
        @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,

        //only one response per request
        @Min(1) @Max(1) Integer n,
        Boolean stream,
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) @Size(max = 4)
        List<String> stop,
        @JsonProperty("max_tokens") @Min(1) Integer maxTokens,
        @JsonProperty("max_completion_tokens") @Min(1) Integer maxCompletionTokens,
        //jsonprop maps the json field to component or object used in appn
        @JsonProperty("top_p") @DecimalMin("0.0") @DecimalMax("1.0") Double topP,
        @JsonProperty("presence_penalty") @DecimalMin("-2.0") @DecimalMax("2.0")
                Double presencePenalty,
        @JsonProperty("frequency_penalty") @DecimalMin("-2.0") @DecimalMax("2.0")
        Double frequencyPenalty,
        Integer seed,
        @Size(max = 256) String user
){
}
