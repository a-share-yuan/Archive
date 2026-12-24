package com.fssc.archive.framework.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * 显式提供 Jackson 2（{@code com.fasterxml.jackson}）的 {@link ObjectMapper} bean。
 *
 * <p><b>为什么必须自己提供</b>：Spring Boot 4 把 JSON 栈默认切到了 Jackson 3
 * （{@code tools.jackson.databind.json.JsonMapper}）——其
 * {@code JacksonAutoConfiguration} 只注册 Jackson 3 的 JsonMapper bean，
 * <b>不再注册 Jackson 2 的 ObjectMapper</b>。而本工程（沿用 FSSC 的 Jackson 2 技术栈）
 * 有 8 个类以构造器方式注入了 Jackson 2 的 ObjectMapper：
 * {@code ArchiveDestroyService / ArchiveInboundController / ArchiveInboundService /
 * AccountingSystemHttpClient / ArchiveFascicleService / ArchiveIntakeService /
 * ArchiveSupervisionService} 等。若不显式提供，启动即报
 * {@code No qualifying bean of type 'com.fasterxml.jackson.databind.ObjectMapper'}。
 *
 * <p>此 bean 与 SB4 的 Jackson 3 JsonMapper <b>并存不冲突</b>：两者类型不同，
 * Jackson 2 注入点拿本 bean，SB4 自身的 MVC/Actuator 走 Jackson 3。
 * 标记 {@link Primary} 是为了让同时按父接口注入的歧义场景稳定选中本 bean。
 *
 * <p>序列化口径与 application.yml 的 jackson 配置保持一致：
 * 忽略 null、时间写为 ISO-8601、未知字段不报错。
 */
@Configuration
public class Jackson2ObjectMapperConfig {

    @Bean
    @Primary
    public ObjectMapper archiveJackson2ObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return mapper;
    }
}
