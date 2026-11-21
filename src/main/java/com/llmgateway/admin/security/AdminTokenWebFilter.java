package com.llmgateway.admin.security;

import com.llmgateway.admin.config.AdminProperties;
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

import java.awt.image.DataBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class AdminTokenWebFilter implements WebFilter {

    private static final String BEARER = "Bearer";

    private static final PathPatternParser PARSER = PathPatternParser.defaultInstance;
    private static final PathPattern DATA_PLANE = PARSER.parse("/v1/**");
    private static final PathPattern ACTUATOR = PARSER.parse("/actuator/**");

    //response data is send in bytes over network cause we use databuffer ...
    private final byte[] expectedToken;
    AdminTokenWebFilter(AdminProperties properties){
        this.expectedToken = properties.apiToken().getBytes(StandardCharsets.UTF_8);
    }
    private static final byte[] UNAUTHORIZED_BODY =
            ("{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,"
                    + "\"detail\":\"Missing or invalid admin credentials.\"}")
                    .getBytes(StandardCharsets.UTF_8);


    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var path = exchange.getRequest().getPath().pathWithinApplication();
        if(DATA_PLANE.matches(path) || ACTUATOR.matches(path)){
            return chain.filter(exchange);
        }
        //it dont match means its not customer path
        String header = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if(header != null && header.startsWith(BEARER)){
            //stred the token in byte format
            byte[]present = header.substring(BEARER.length()).getBytes(StandardCharsets.UTF_8);
            //it compares two byte stream
            if(MessageDigest.isEqual(present,expectedToken)){
                return chain.filter(exchange);
            }
        }
        return unauthorized(exchange);
    }

//    ServerHttpResponse is an object in Spring WebFlux that represents the HTTP response your server sends back to the client.
    private static  Mono<Void> unauthorized(ServerWebExchange exchange){
        ServerHttpResponse  response = (ServerHttpResponse) exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE , "Bearer");
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        DataBuffer body = response.bufferFactory().wrap(UNAUTHORIZED_BODY);
        return response.writeWith(Mono.just(body));
    }
}
//what happens is we store token in string make in bytes array compare both clinet and stores byte array and wrap thiese bytes arrayu in dataBuffer cause writeWith which write response in http response requires dataBuffer object