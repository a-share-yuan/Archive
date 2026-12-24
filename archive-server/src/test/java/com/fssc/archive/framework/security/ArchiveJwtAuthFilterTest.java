package com.fssc.archive.framework.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;

class ArchiveJwtAuthFilterTest {

    private final ArchiveTokenService tokenService = mock(ArchiveTokenService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ArchiveJwtAuthFilter filter = new ArchiveJwtAuthFilter(tokenService, objectMapper);

    @Test
    void missingTokenReturnsUniformUnauthorizedJson() throws Exception {
        MockHttpServletRequest request = request();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        JsonNode body = objectMapper.readTree(response.getContentAsByteArray());
        assertEquals(401, body.path("code").asInt());
        assertEquals("未登录或登录已过期：缺少认证 Token", body.path("msg").asText());
        verify(tokenService, never()).parseToken(anyString());
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void malformedTokenReturnsValidJsonWithoutParserDetails() throws Exception {
        MockHttpServletRequest request = request();
        request.addHeader("Authorization", "Bearer invalid.token.value");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        when(tokenService.parseToken("invalid.token.value"))
                .thenThrow(new IllegalArgumentException("parser failure\nwith a second line"));

        filter.doFilter(request, response, chain);

        JsonNode body = objectMapper.readTree(response.getContentAsByteArray());
        assertEquals(401, body.path("code").asInt());
        assertEquals("未登录或登录已过期：认证 Token 无效或已过期", body.path("msg").asText());
        verify(chain, never()).doFilter(request, response);
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tenant/compliance/archive/page");
        request.setRequestURI("/api/tenant/compliance/archive/page");
        return request;
    }
}
