package com.llmgateway.gateway.auth;

import com.llmgateway.gateway.GatewayPrincipal;
import com.llmgateway.shared.RateLimitTier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import java.util.UUID;

@RestController
public class WhoAmIController {

    record WhoAmI(UUID tenantId, UUID keyId, RateLimitTier tier){

    }

    //whoever sends request it gives data about it
    @GetMapping("/v1/whoami")
    Mono<WhoAmI> WhoAmI(ServerWebExchange exchange){
        GatewayPrincipal principal = GatewayPrincipal.from(exchange).orElseThrow();
        return Mono.just(new WhoAmI(principal.tenantId(), principal.keyId(), principal.tier()));
    }
}
