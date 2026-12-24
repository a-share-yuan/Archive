package com.fssc.archive.framework.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * 显式提供 {@link RestClient.Builder}。
 *
 * <p>Spring Boot 4.x 不再像 3.x 那样自动注册该 Bean；而
 * {@code AccountingSystemHttpClient} 在 {@code archive.integration.mode=http} 时
 * 通过构造器注入它，缺 bean 会导致整个 ApplicationContext 启动失败。
 * 这里补一个最小实现，且用 {@link ConditionalOnMissingBean} 保护，
 * 避免未来 Spring 恢复自动注册时产生冲突。</p>
 */
@Configuration(proxyBeanMethods = false)
public class RestClientConfig {

    @Bean
    @ConditionalOnMissingBean(RestClient.Builder.class)
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }
}
