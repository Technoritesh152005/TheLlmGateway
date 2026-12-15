package com.llmgateway.provider.compatible;

import io.netty.channel.ChannelOption;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.resources.ConnectionProvider;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class CompatibleProvidersConfig {

    //these are all thwe adapter created in object form
    @Bean
    CompatibleProviderAdapter groqAdapter(CompatibleProvidersProperties properties, WebClient.Builder builder, ProviderMetrics metrics){
        //this create config and pool and webclient so that adapter use it to communicate;
        return create()
    }





    //this creates http connection(httpclient) connection pool and webclinet and makes the adapter ready to use
    private static CompatibleProviderAdapter create(
            String id,
            CompatibleProvidersProperties properties,
            WebClient.Builder builder
            ProviderMetrics metrics
    ){

        //choose all the properties of the provider
        CompatibleProvidersProperties.Settings settings = properties.compatible().get(id);
        if (settings == null) {
            throw new IllegalStateException(
                    "Missing settings 'provider.compatible." + id + "' in application.yml");
        }

        //make the connection pool for this id(model/provider)
        ConnectionProvider pool =
                ConnectionProvider.builder(id)
                        .maxConnections(settings.maxConnections())
                        .pendingAcquireMaxCount(settings.maxConnections() * 5)
                        .pendingAcquireTimeout(settings.pendingAcquireTimeout())
                        .maxIdleTime(Duration.ofSeconds(30))
                        .maxLifeTime(Duration.ofMinutes(5))
                        .evictInBackground(Duration.ofSeconds(60))
                        .metrics(true)
                        .build();

        //now build httpClient which manage the undercling infra
        HttpClient httpClient =  HttpClient.create(pool)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, (int) settings.connectTimeout().toMillis())
                .responseTimeout(settings.responseTimeout())
                .compress(true);

        //now make webclient
        WebClient client =
                builder
                        .baseUrl(settings.baseUrl())
                        .clientConnector(new ReactorClientHttpConnector(httpClient))
                        .codecs(
                                codecs ->
                                        codecs.defaultCodecs().maxInMemorySize((int) settings.maxResponseSize().toBytes()))
                        .build();

        //now return the adapter so that it can be used to make htto request to particular provider
        //so that each adapter chat method can be used to communicate with provider
        return new CompatibleProviderAdapter();

    }

}
