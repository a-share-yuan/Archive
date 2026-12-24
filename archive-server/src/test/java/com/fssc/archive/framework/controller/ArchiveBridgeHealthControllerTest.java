package com.fssc.archive.framework.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.integration.ArchiveBridgeSigner;

class ArchiveBridgeHealthControllerTest {

    private final ArchiveBridgeHealthController controller = new ArchiveBridgeHealthController(
            new ArchiveBridgeSigner(new ArchiveCryptoService("legacy")));
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "mode", "http");
        ReflectionTestUtils.setField(controller, "secret", "");
        ReflectionTestUtils.setField(controller, "baseUrl", "http://127.0.0.1:8089");
        ReflectionTestUtils.setField(controller, "probeTenantId", 1L);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void missingSecretFailsClosedWithUnifiedEnvelope() throws Exception {
        mvc.perform(get("/api/health/bridge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.secretConfigured").value(false))
                .andExpect(jsonPath("$.data.status").value("DOWN"))
                .andExpect(jsonPath("$.data.probe.roundTrip").value("SKIPPED"));
    }

    @Test
    void weakSecretFailsClosed() throws Exception {
        ReflectionTestUtils.setField(controller, "secret", "short");
        mvc.perform(get("/api/health/bridge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DOWN"));
    }

    @Test
    void explicitStubModeReportsLocalFallback() throws Exception {
        ReflectionTestUtils.setField(controller, "mode", "stub");
        mvc.perform(get("/api/health/bridge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.probe.roundTrip").value("SKIPPED"));
    }
}
