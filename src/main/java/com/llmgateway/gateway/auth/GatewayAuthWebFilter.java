package com.llmgateway.gateway.auth;//Spring webfilter is a checkpoint before going to controller. it validate before going to controllerWebFilter is a Spring WebFlux interface used to intercept HTTP requests before they reach your controller or handler.
//It receives two important objects:
//Object	Purpose
//ServerWebExchange	Contains the current HTTP request, response and request attributes
//WebFilterChain	Allows the request to continue to the next filter or handler

import com.llmgateway.gateway.auth.ApiKeyAuthenticator;
import com.llmgateway.gateway.auth.GatewayAuthProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

@Component
 class GatewayAuthWebFilter implements WebFilter {

    //this creates a url path pattern, it must be /v1/ anything
    private static final PathPattern DATA_PLANE = PathPatternParser.defaultInstance.parse("/v1/**");
    private static final String BEARER = "Bearer";

    private  final ApiKeyAuthenticator authenticator;

    GatewayAuthWebFilter(ApiKeyAuthenticator a){
    this.authenticator = a;
    }

    //it gives two object. the exchange information
//    Object	Purpose
//    ServerWebExchange	Contains the current HTTP request, response and request attributes
//    WebFilterChain	Allows the request to continue to the next filter or handler
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {

        if(!DATA_PLANE.matches(exchange.getRequest().getPath().pathWithinApplication())){
           //call the other filter. like chaining like .then()
            return chain.filter(exchange);
        }
        String header = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if(header == null || !header.startsWith(BEARER)){
            return reject(exchange, AuthResult.missingKey());
        }
    }

    private Mono<Void> reject(ServerWebExchange exchange, AuthResult.Rejected rejected) {
        return Mono.empty();
    }


}