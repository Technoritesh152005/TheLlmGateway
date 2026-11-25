package com.llmgateway.gateway.api;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.web.reactive.config.WebFluxConfigurer;

@Configuration(proxyBeanMethods = false)
public class GatewayWebConfig implements WebFluxConfigurer {

    private final GatewayApiProperties props;
    GatewayWebConfig(GatewayApiProperties p){
        this.props = p;
    }

    @Override
    //this takes or modifies httpcodecs
    public void configureHttpMessageCodecs(ServerCodecConfigurer configurer){
        configurer.defaultCodecs().maxInMemorySize((int)props.maxRequestSize().toBytes());
    }
    //http msg codecs is a service or comp which converts ur http request like json body and map to
//    java or app used dto like chatcompletionrequest. so we take ths data in stream put them in buffer and if buffer size increase prop predefined size then sorry boss
}
