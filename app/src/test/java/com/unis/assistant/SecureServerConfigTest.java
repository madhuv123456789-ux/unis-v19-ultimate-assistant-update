package com.unis.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SecureServerConfigTest {
    @Test
    public void lockedConfigIgnoresLocalStageAndLegacyUrls() {
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                true,
                "https://public.uniscloud.app",
                "https://192.168.150.102:8080",
                "https://10.0.0.5:8080",
                "https://staging.uniscloud.app",
                "https://legacy.uniscloud.app"
        );

        assertEquals("https://public.uniscloud.app", resolved);
    }

    @Test
    public void unlockedConfigUsesStagedHttpsOnlyWhenSecureDefaultIsMissing() {
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                false,
                "",
                "https://staged.uniscloud.app",
                "https://legacy.uniscloud.app",
                "https://fallback.uniscloud.app"
        );

        assertEquals("https://staged.uniscloud.app", resolved);
    }

    @Test
    public void unlockedConfigPrefersStagedUrlOverEmbeddedDefault() {
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                false,
                "https://embedded.uniscloud.app",
                "https://staged.uniscloud.app",
                "https://legacy.uniscloud.app",
                "https://fallback.uniscloud.app"
        );

        assertEquals("https://staged.uniscloud.app", resolved);
    }

    @Test
    public void unlockedConfigFallsBackToEmbeddedDefaultWithoutStagedUrl() {
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                false,
                "https://embedded.uniscloud.app",
                "",
                "",
                "https://fallback.uniscloud.app"
        );

        assertEquals("https://embedded.uniscloud.app", resolved);
    }

    @Test
    public void lockedConfigFallsBackToSecureEnvironmentWhenDefaultIsMissing() {
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                true,
                "",
                "",
                "",
                "https://fallback.uniscloud.app"
        );

        assertEquals("https://fallback.uniscloud.app", resolved);
    }

    @Test
    public void retiredApiHostnameFallsBackToCurrentEmbeddedDefault() {
        String resolved = SecureServerConfig.resolvePrimaryUrl(
                false,
                "https://unis.unis-assistant.in",
                "https://api.unis-assistant.in",
                ""
        );

        assertEquals("https://unis.unis-assistant.in", resolved);
    }

    @Test
    public void placeholderExampleDomainsAreRejected() {
        assertEquals(false, SecureServerConfig.isValidHttpsUrl("https://your-public-backend.example.com"));
        assertEquals(false, SecureServerConfig.isValidHttpsUrl("https://example.com"));
        assertEquals(false, SecureServerConfig.isValidHttpsUrl("https://api.unis-assistant.in"));
        assertEquals(true, SecureServerConfig.isValidHttpsUrl("https://api.unisapp.com"));
    }

    @Test
    public void localhostDevUrlsAreAcceptedForSecureLocalDevelopment() {
        assertEquals(true, SecureServerConfig.isValidHttpsUrl("https://localhost:8080"));
        assertEquals(true, SecureServerConfig.isValidHttpsUrl("https://127.0.0.1:8080"));
        assertEquals(true, SecureServerConfig.isValidHttpsUrl("https://local.unis.test:8443"));
    }

    @Test
    public void backendUrlsAllowHttpsOrPrivateLanHttpOnly() {
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://localhost:8080"));
        assertEquals(true, SecureServerConfig.isValidBackendUrl("http://192.168.1.20:8080"));
        assertEquals(true, SecureServerConfig.isValidBackendUrl("http://10.0.0.5:8080"));
        assertEquals(true, SecureServerConfig.isValidBackendUrl("http://172.20.1.50:8080"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://api.unisapp.com"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://[::1]:8080"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://[fd00::1]:8443"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://192.168.1.20:3000/path"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://192.168.1.20:3000/?token=x"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://user@192.168.1.20:8080"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://192.168.1.256:8080"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://192.168.1.20:99999"));
        assertEquals(false, SecureServerConfig.isValidBackendUrl("http://192.168.001.20:8080"));
        assertEquals(true, SecureServerConfig.isValidBackendUrl("https://localhost:8080"));
        assertEquals(true, SecureServerConfig.isValidBackendUrl("https://192.168.1.20:3000"));
    }

    @Test
    public void resolverUsesExplicitPrivateLanHttpBeforeCloudflareHttps() {
        assertEquals(
                "http://192.168.1.20:4173",
                SecureServerConfig.resolvePrimaryUrl(
                        false,
                        "",
                        "http://192.168.1.20:4173",
                        "",
                        "https://fallback.uniscloud.app"
                )
        );
    }

    @Test
    public void lockedPrimaryConfigStillIgnoresLocalStagedUrls() {
        assertEquals(
                "https://public.uniscloud.app",
                SecureServerConfig.resolvePrimaryUrl(
                        true,
                        "https://public.uniscloud.app",
                        "http://192.168.1.20:8080",
                        "",
                        "https://fallback.uniscloud.app"
                )
        );
    }
}
