package com.llmgateway.gateway.api;

import com.llmgateway.gateway.GatewayPrincipal;
import com.llmgateway.ratelimit.RateLimitDecision;
import com.llmgateway.ratelimit.RateLimitRequest;
import com.llmgateway.ratelimit.RateLimiter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@Component
public class RateLimitWebFilter implements WebFilter {

    static final String LIMIT_HEADER = "X-RateLimit-Limit-Requests";
    static final String REMAINING_HEADER = "X-RateLimit-Remaining-Requests";
    static final String RESET_HEADER = "X-RateLimit-Reset-Requests";

    private static final PathPattern DATA_PLANE = PathPatternParser.defaultInstance.parse("/v1/**");

    private final RateLimiter limiter;
    RateLimitWebFilter (RateLimiter limiter){
        this.limiter = limiter;
    }


    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        //if path doesn mathc with our predefined
        if(!DATA_PLANE.matches(exchange.getRequest().getPath().pathWithinApplication())){
            return chain.filter(exchange);
        }
        //it gets the identity of the user from the infromation
        Optional<GatewayPrincipal> principal = GatewayPrincipal.from(exchange);
        if(principal.isEmpty()){
            return chain.filter(exchange);
        }

        GatewayPrincipal caller = principal.get();
        return limiter.tryAcquire(new RateLimitRequest(caller.tenantId(),caller.keyId(),caller.tier()))
                .flatMap(
                        decision -> {
                            //this builts header for us
                            addHeaders((ServerHttpResponse) exchange.getResponse(),decision);
                            return decision.allowed()? chain.filter(exchange) : reject(exchange);
                        }
                );
    }

    //it just add headers to the response
    private static void addHeaders(ServerHttpResponse response , RateLimitDecision decision){
        response.set(LIMIT_HEADER, Long.toString(decision.limit()));
        response.set(REMAINING_HEADER, Long.toString(decision.remaining()));
        response.set(RESET_HEADER, Long.toString(decision.resetSeconds()));
    }

    private static Mono<Void> reject(ServerWebExchange exchange, RateLimitDecision decision){
        ServerHttpResponse response = (ServerHttpResponse) exchange.getResponse();
        long retryAfter = decision.retryAfterMillis();

       HttpStatus  status = HttpStatus.TOO_MANY_REQUESTS;
       String code ;
       String message ;
        switch (decision.reason()) {
            case KEY_RATE -> {
                code = "rate_limit_exceeded";
                message = "Rate limit reached for this API key. Please retry after " + retryAfter + " seconds.";
            }
            case TENANT_RATE -> {
                code = "rate_limit_exceeded";
                message = "Rate limit reached for your organization. Please retry after " + retryAfter + " seconds.";
            }
            case QUOTA -> {
                code = "quota_exceeded";
                message = "Daily request quota exceeded. It resets at 00:00 UTC, in " + retryAfter + " seconds.";
            }
            default -> { // UNAVAILABLE: the limiter is down and the fail mode is "closed"
                status = HttpStatus.SERVICE_UNAVAILABLE;
                code = "rate_limiter_unavailable";
                message = "Rate limiting is temporarily unavailable. Please retry shortly.";
            }
        }

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER , Long.toString(decision.retryAfterSeconds()));
        String type = decision.reason() == RateLimitDecision.Reason.UNAVAILABLE ? "server_error" : "rate_limit_error";
        byte[] body = OpenAiErrorResponse.of(message, type, null, code).toJson().getBytes(StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));



    }
}
