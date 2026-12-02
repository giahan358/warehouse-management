package com.warehouse.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

class GoogleOAuth2ClientConfigTest {
    private final GoogleOAuth2ClientConfig config = new GoogleOAuth2ClientConfig();

    @Test
    void registersGoogleAuthorizationCodeClientWithOpenIdProfileScopes() {
        ClientRegistrationRepository repository =
                config.clientRegistrationRepository("test-client-id", "test-client-secret");
        var registration = repository.findByRegistrationId("google");

        assertEquals("test-client-id", registration.getClientId());
        assertEquals("test-client-secret", registration.getClientSecret());
        assertEquals("google", registration.getRegistrationId());
        assertEquals("https://accounts.google.com/o/oauth2/v2/auth", registration.getProviderDetails().getAuthorizationUri());
        assertEquals("https://oauth2.googleapis.com/token", registration.getProviderDetails().getTokenUri());
        assertEquals("https://openidconnect.googleapis.com/v1/userinfo", registration.getProviderDetails().getUserInfoEndpoint().getUri());
        assertEquals("sub", registration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName());
        assertEquals(java.util.Set.of("email", "profile"), registration.getScopes());
    }

    @Test
    void rejectsBlankCredentialsWhenGoogleLoginIsEnabled() {
        assertThrows(IllegalStateException.class, () -> config.clientRegistrationRepository("", "secret"));
        assertThrows(IllegalStateException.class, () -> config.clientRegistrationRepository("client-id", " "));
    }
}
