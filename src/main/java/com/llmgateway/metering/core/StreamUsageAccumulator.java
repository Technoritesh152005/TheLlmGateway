package com.llmgateway.metering.core;

import com.llmgateway.metering.Usage;
import com.llmgateway.metering.TokenEstimator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows a stream chunk by chunk and keeps only COUNTERS (never the text), so memory use does not
 * grow with the length of the answer. At the end it tells how many tokens were used:
 *
 * <ul>
 *   <li>the provider's own numbers if a usage chunk arrived (exact), otherwise
 *   <li>an estimate: our prompt count + the characters of the streamed text divided by 4.
 * </ul>
 *
 * Not thread-safe on purpose: one stream is processed by one signal at a time.
 */
final class StreamUsageAccumulator {

    private static final Pattern CONTENT = Pattern.compile("\"content\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"");
    private static final Pattern PROMPT = Pattern.compile("\"prompt_tokens\"\\s*:\\s*(\\d+)");
    private static final Pattern COMPLETION = Pattern.compile("\"completion_tokens\"\\s*:\\s*(\\d+)");
    private static final Pattern EMPTY_CHOICES = Pattern.compile("\"choices\"\\s*:\\s*\\[\\s*\\]");

    private final boolean clientWantsUsage;
    private long contentChars;
    private long chunks;
    private long reportedPrompt = -1;
    private long reportedCompletion = -1;

    StreamUsageAccumulator(boolean clientWantsUsage) {
        this.clientWantsUsage = clientWantsUsage;
    }

    /**
     * Looks at one chunk.
     *
     * @return true if the chunk should be forwarded to the client. A chunk that only carries usage (no
     *     choices) is dropped when the client never asked for usage: we requested it for billing.
     */
    boolean accept(String chunk) {
        chunks++;
        boolean usageOnly = false;
        int usageAt = usageObjectAt(chunk);
        if (usageAt >= 0) {
            String tail = chunk.substring(usageAt);
            long prompt = number(PROMPT, tail);
            long completion = number(COMPLETION, tail);
            if (prompt >= 0 && completion >= 0) {
                reportedPrompt = prompt;
                reportedCompletion = completion;
            }
            usageOnly = EMPTY_CHOICES.matcher(chunk).find();
        }
        if (!usageOnly) {
            Matcher content = CONTENT.matcher(chunk);
            while (content.find()) {
                contentChars += content.group(1).length();
            }
        }
        return clientWantsUsage || !usageOnly;
    }

    boolean sawChunks() {
        return chunks > 0;
    }

    boolean providerReportedUsage() {
        return reportedPrompt >= 0;
    }

    /** The final numbers (exact if reported, otherwise estimated from what streamed). */
    Usage usage(long estimatedPromptTokens) {
        if (providerReportedUsage()) {
            return new Usage(reportedPrompt, reportedCompletion, false);
        }
        return new Usage(estimatedPromptTokens, TokenEstimator.approximate(contentChars), true);
    }

    /** Index of {@code "usage":{...}} in the chunk, or -1 (also for {@code "usage":null}). */
    private static int usageObjectAt(String chunk) {
        int key = chunk.indexOf("\"usage\"");
        if (key < 0) {
            return -1;
        }
        int i = key + "\"usage\"".length();
        while (i < chunk.length() && (chunk.charAt(i) == ' ' || chunk.charAt(i) == ':')) {
            i++;
        }
        return i < chunk.length() && chunk.charAt(i) == '{' ? i : -1;
    }

    private static long number(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : -1;
    }
}
