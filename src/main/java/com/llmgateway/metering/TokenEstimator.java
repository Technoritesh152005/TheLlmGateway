package com.llmgateway.metering;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import com.llmgateway.provider.ChatMessage;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Counts tokens ourselves (OpenAI's cl100k tokenizer). Used when a provider reports no usage, when a
 * stream is cut short, and to reserve tokens BEFORE a call. It is an ESTIMATE: other models tokenize
 * a little differently, so billing uses the provider's own numbers whenever it sends them.
 */
@Component
public class TokenEstimator {

    // Counting a huge text exactly costs CPU on the event loop; beyond this size use ~4 chars/token.
    private static final int APPROXIMATE_ABOVE_CHARS = 50_000;
    private static final int CHARS_PER_TOKEN = 4;

    private final Encoding encoding = Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

    public long count(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        if (text.length() > APPROXIMATE_ABOVE_CHARS) {
            return approximate(text.length());
        }
        return encoding.countTokens(text);
    }

    /** Tokens of the prompt: the text of every message plus the small fixed overhead the format adds. */
    public long estimatePrompt(List<ChatMessage> messages) {
        long total = 3; // every reply is primed with a few tokens
        for (ChatMessage message : messages) {
            total += 4 + count(message.content()) + count(message.role());
        }
        return total;
    }

    /** Characters -> tokens, rounded up. */
    public static long approximate(long characters) {
        return (characters + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN;
    }
}
