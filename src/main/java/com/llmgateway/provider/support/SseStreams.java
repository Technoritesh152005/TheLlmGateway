package com.llmgateway.provider.support;

import com.llmgateway.provider.ProviderException;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.SynchronousSink;

/**
 * Turns a provider's streaming HTTP answer (Server-Sent Events) into a Flux of chunk strings.
 * Every adapter uses this one helper, so the streaming rules live in exactly one place.
 *
 * <p>What SSE looks like on the wire (each event is "data: ..." followed by a blank line):
 *
 * <pre>
 *   data: {"id":"1","choices":[{"delta":{"content":"Hel"}}]}
 *   data: {"id":"1","choices":[{"delta":{"content":"lo"}}]}
 *   data: [DONE]
 * </pre>
 *
 * <p>JS idea: reading an EventSource / a fetch() ReadableStream line by line.
 */
public final class SseStreams {

    private static final String DONE = "[DONE]";

    // An in-stream error looks like {"error": ...} (Gemini may wrap it in a list: [{"error": ...}]).
    // Only matches when "error" is the FIRST key, so normal chunks containing the word are safe.
    private static final Pattern ERROR_EVENT = Pattern.compile("^\\s*\\[?\\s*\\{\\s*\"error\"\\s*:");

    private SseStreams() {}

    /**
     * @param response the prepared request (already sent with Accept: text/event-stream and with the
     *     HTTP-error handling attached by the adapter)
     * @param idleTimeout the longest silence allowed between two chunks; a stalled provider is cut off
     * @return one JSON string per chunk. Backpressure works end to end: if the client reads slowly,
     *     we read slowly from the provider instead of piling data up in memory.
     */
    public static Flux<String> dataChunks(
            WebClient.ResponseSpec response, String providerId, Duration idleTimeout) {
        return response
                .bodyToFlux(String.class) // Spring's SSE reader gives us the text after "data:" per event
                // Skip keep-alive/comment events (empty data) and the final [DONE] marker. We let the
                // provider finish the stream by itself (instead of cancelling at [DONE]) so the HTTP
                // connection can go back to the pool and be reused.
                .filter(data -> !data.isBlank() && !DONE.equals(data.strip()))
                .<String>handle((data, sink) -> passOrFail(data, providerId, sink))
                // Flux.timeout(duration) = maximum silence between two elements (an idle timeout).
                .timeout(idleTimeout);
    }

    private static void passOrFail(String data, String providerId, SynchronousSink<String> sink) {
        if (isErrorEvent(data)) {
            // Do not copy the provider's text to the caller: it may contain internal details.
            sink.error(
                    ProviderException.upstreamError(providerId, providerId + " reported an error while streaming."));
        } else {
            sink.next(data);
        }
    }

    /** True if this event is an error object instead of a normal answer chunk. */
    static boolean isErrorEvent(String data) {
        return ERROR_EVENT.matcher(data).find();
    }
}
