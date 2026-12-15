package com.llmgateway.gateway.auth;//Spring webfilter is a checkpoint before going to controller. it validate before going to controllerWebFilter is a Spring WebFlux interface used to intercept HTTP requests before they reach your controller or handler.
//It receives two important objects:
//Object	Purpose
//ServerWebExchange	Contains the current HTTP request, response and request attributes
//WebFilterChain	Allows the request to continue to the next filter or handler

import com.llmgateway.gateway.GatewayPrincipal;
import com.llmgateway.gateway.auth.ApiKeyAuthenticator;
import com.llmgateway.gateway.auth.GatewayAuthProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.awt.image.DataBuffer;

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

        //use flatmap when we need to perform a particular opn on reactive publisher and return other reactive publisher
        return authenticator.authenticate(header.substring(BEARER.length()).trim()).flatMap(
                result -> switch(result){
                    case AuthResult.Authenticated authenticated-> {
                        exchange.getAttributes().put(GatewayPrincipal.ATTRIBUTE, authenticated.principal());
                        yield  chain.filter(exchange);
                    }
                    case AuthResult.Rejected rejected -> reject(exchange, rejected);
                }
        );

    }

    private Mono<Void> reject(ServerWebExchange exchange, AuthResult.Rejected rejected) {
        ServerHttpResponse response = (ServerHttpResponse) exchange.getResponse();
        response.setStatusCode(rejected.status());
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.CACHE_CONTROL, "no-store");
        //it tells clinet that server uses bearer authentication plan auth
        if(rejected.status().value() == 401){
            response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        String json =
                "{\"error\":{\"message\":"
                        + JsonStrings.quote(rejected.message())
                        + ",\"type\":"
                        + JsonStrings.quote(rejected.type())
                        + ",\"param\":null,\"code\":"
                        + JsonStrings.quote(rejected.code())
                        + "}}";\
//        reactive HTTP response writer works with DataBuffer objects.
        DataBuffer body = response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
//                        writeWith writes data buffer in http response body
return response.writeWith(Mono.just(body));
    }


}