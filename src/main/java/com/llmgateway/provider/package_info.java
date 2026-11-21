/**
 * Provider module: talks to the LLM companies (OpenAI now; Anthropic and Groq later).
 *
 * <p>Public API = the types in THIS package: the unified request/response models, the
 * {@link com.llmgateway.provider.ProviderAdapter} interface, the registry and the error type.
 * Sub-packages (openai, support) are internal, so other modules cannot depend on them.
 */
@ApplicationModule(displayName = "Provider adapters", allowedDependencies = "shared")
package com.llmgateway.provider;

import org.springframework.modulith.ApplicationModule;
