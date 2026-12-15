package com.llmgateway.metering;

/**
 * Tokens used by one request.
 *
 * @param estimated true when WE counted (the provider reported nothing, or the stream was cut short)
 */
public record Usage(long promptTokens, long completionTokens, boolean estimated) {

    public long totalTokens() {
        return promptTokens + completionTokens;
    }
}
