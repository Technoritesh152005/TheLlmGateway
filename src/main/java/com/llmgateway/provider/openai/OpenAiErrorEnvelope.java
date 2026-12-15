package com.llmgateway.provider.openai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The shape of an error body from OpenAI: { "error": { "message": "..." } }.
 * We only read the message so we can pass a helpful explanation to the caller.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record OpenAiErrorEnvelope(Body error) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Body(String message) {}

    /** The message, or "" when the body had none. */
    String messageOrEmpty() {
        return error == null || error.message() == null ? "" : error.message();
    }
}
