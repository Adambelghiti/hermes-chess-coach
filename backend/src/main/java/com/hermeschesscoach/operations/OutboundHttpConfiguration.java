package com.hermeschesscoach.operations;

import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.io.IOException;
import java.net.HttpURLConnection;

@Configuration(proxyBeanMethods = false)
public class OutboundHttpConfiguration {
    @Bean RestClientCustomizer boundedOutboundClient() {
        return builder -> {
            var factory = new SimpleClientHttpRequestFactory() {
                @Override protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                    super.prepareConnection(connection, method);
                    connection.setInstanceFollowRedirects(false);
                }
            };
            factory.setConnectTimeout(3000); factory.setReadTimeout(5000);
            builder.requestFactory(factory);
        };
    }
}
