package com.llmgateway.provider.openai;
//in this class all properties of ai is applied to tis config. the bean declared here which is a webclient for openai is then given to adapter to communicate with openai throught http in non reactive or non blocking way

import io.netty.channel.ChannelOption;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.resources.ConnectionProvider;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class OpenAiConfig {

//    pool of reusable webclinet connection
    @Bean(destroyMethod = "dispose")
    ConnectionProvider openaiConnectionProvider(OpenAiProperties properties){
        return ConnectionProvider.builder("openai")
                .maxConnections(properties.maxConnections())
              // Requests beyond the pool size wait in a queue (bounded), and give up after the timeout.
                .pendingAcquireMaxCount(properties.maxConnections()*5)
                .pendingAcquireTimeout(properties.pendingAcquireTimeout())
                //close the connection if its idle more than 30s
                .maxIdleTime(Duration.ofSeconds(30))
                .maxLifeTime(Duration.ofMinutes(5))
                //periodically checks these condition every 60s
                .evictInBackground(Duration.ofSeconds(60))
                //enabling connection pool metrics through micrometer
                .metrics(true)
                .build();
    }
    //this makes webclient for open ai and acquiring the properties to make http request
    @Bean("openAiWebClient")
    WebClient openaiWebClient(OpenAiProperties props, ConnectionProvider connectionProvider, WebClient.Builder builder){
        HttpClient httpClient =
                HttpClient.create(openAiConnectionProvider)
                        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, (int) props.connectTimeout().toMillis())
                        .responseTimeout(props.responseTimeout())
                        // Ask for gzip answers: smaller downloads.
                        .compress(true);

        return builder
                .baseUrl(props.baseUrl())
                //connect webclient with httpclient
                .clientConnector(new ReactorClientHttpConnector())
                // Cap how much of an answer may be held in memory at once.
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize((int) props.maxResponseSize().toBytes()))
                .build();
    }
}
