package com.llmgateway.metering;
import com.llmgateway.provider.ChatCompletionResponse;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

//provides information about the usgae
public record UsageContext
        (
                String requestId,
                UUID tenantId,
                UUID keyId,
                String requestedModel,
                long estimatedPromptTokens,
                boolean clientWantsUsage,
                Supplier<String> provider,
                IntSupplier attempts,
                Consumer<ChatCompletionResponse.Usage> onUsage


        )
{
}
