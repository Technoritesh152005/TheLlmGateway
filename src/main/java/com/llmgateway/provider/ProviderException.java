package com.llmgateway.provider;

//here we make an exception and call runtime const to treat this as runtime and handle it
public class ProviderException extends RuntimeException{

    public enum Kind{
        /** The caller's request is wrong (bad parameter, too long...). Retrying will not help. */
        INVALID_REQUEST,
        /** The model name is unknown. Retrying the same model will not help. */
        MODEL_NOT_FOUND,
        /** The provider rejected OUR credentials (a gateway configuration problem). */
        UPSTREAM_AUTH,
        /** The provider is rate limiting the gateway. */
        RATE_LIMITED,
        /** The provider returned a server error or an unreadable answer. */
        UPSTREAM_ERROR,
        /** The provider took too long. */
        TIMEOUT,
        /** The provider could not be reached, or is not configured. */
        UNAVAILABLE
    }

    private final Kind kind;
    private final String providerId;

    public ProviderException(Kind kind, String providerId, String message) {
        super(message,null,false,false);
        this.kind = kind;
        this.providerId = providerId;
    }
    public Kind kind(){
        return kind;
    }
    public String providerId() {
        return providerId;
    }

    //can we try another model or retry?
    public boolean retry(){
        return kind != Kind.INVALID_REQUEST && kind != Kind.MODEL_NOT_FOUND;
    }


    public static ProviderException modelNotFound(String model) {
        return new ProviderException(
                Kind.MODEL_NOT_FOUND,
                "gateway",
                "The model '" + model + "' does not exist or is not supported by this gateway.");
    }

    public static ProviderException timeout(String providerId) {
        return new ProviderException(Kind.TIMEOUT, providerId, providerId + " timed out.");
    }

    public static ProviderException unavailable(String providerId, String message) {
        return new ProviderException(Kind.UNAVAILABLE, providerId, message);
    }

    public static ProviderException upstreamError(String providerId, String message) {
        return new ProviderException(Kind.UPSTREAM_ERROR, providerId, message);
    }

//    fromUpstreamStatus() is a factory method that converts an HTTP error status received from an LLM provider into your gateway's common ProviderException.
    public static ProviderException fromUpStreamStatus(
            String providerId, int status, String upStreammsg
    ) {
        String detail = upStreammsg == null ? "" : upStreammsg.strip();
        return switch (status) {
            // The request itself was refused: pass the provider's explanation on to the caller.
            case 400, 409, 413, 422 -> new ProviderException(
                    Kind.INVALID_REQUEST,
                    providerId,
                    detail.isEmpty() ? providerId + " rejected the request." : detail);
            case 404 -> new ProviderException(
                    Kind.MODEL_NOT_FOUND,
                    providerId,
                    detail.isEmpty() ? providerId + " could not find the model." : detail);
            case 401, 403 -> new ProviderException(
                    Kind.UPSTREAM_AUTH, providerId, providerId + " rejected the gateway credentials.");
            case 408 -> timeout(providerId);
            case 429 -> new ProviderException(
                    Kind.RATE_LIMITED, providerId, providerId + " is rate limiting the gateway.");
            default -> new ProviderException(
                    Kind.UPSTREAM_ERROR, providerId, providerId + " returned HTTP " + status + ".");
        };
    }
}

//        In Java, the throw keyword and catch blocks only accept objects that inherit from java.lang.Throwable. A plain Java class cannot be thrown.