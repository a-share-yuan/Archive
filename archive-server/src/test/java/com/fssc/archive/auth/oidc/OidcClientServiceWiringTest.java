package com.fssc.archive.auth.oidc;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.fasterxml.jackson.databind.ObjectMapper;

class OidcClientServiceWiringTest {

    @Test
    void springCanConstructOidcClientAlongsideTestHttpClientConstructor() {
        OidcProperties properties = new OidcProperties();
        OidcLoginSessionStore sessionStore = new OidcLoginSessionStore();
        ObjectMapper objectMapper = new ObjectMapper();

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(OidcProperties.class, () -> properties);
            context.registerBean(OidcLoginSessionStore.class, () -> sessionStore);
            context.registerBean(ObjectMapper.class, () -> objectMapper);
            context.register(OidcClientService.class);
            context.refresh();

            OidcClientService service = context.getBean(OidcClientService.class);
            assertNotNull(service);
            assertSame(properties, context.getBean(OidcProperties.class));
            assertSame(sessionStore, context.getBean(OidcLoginSessionStore.class));
        }
    }
}
