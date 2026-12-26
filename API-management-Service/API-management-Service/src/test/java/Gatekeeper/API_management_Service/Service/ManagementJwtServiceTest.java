package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Configuration.JwtKeyManager;
import Gatekeeper.API_management_Service.Configuration.JwtProperties;
import Gatekeeper.API_management_Service.Entity.ApiConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ManagementJwtServiceTest {
    @Test
    void apiConsumerTokensUseSeparateFiveMinuteDefault() {
        JwtEncoder encoder = mock(JwtEncoder.class);
        JwtKeyManager keys = mock(JwtKeyManager.class);
        when(keys.activeKeyId()).thenReturn("test-key");
        when(encoder.encode(any(JwtEncoderParameters.class))).thenReturn(
                Jwt.withTokenValue("signed-test-token").header("alg", "RS256").subject("test-subject")
                        .issuedAt(java.time.Instant.now()).expiresAt(java.time.Instant.now().plusSeconds(300)).build());
        ApiConsumer consumer = mock(ApiConsumer.class);
        when(consumer.getId()).thenReturn(11L);
        when(consumer.getOrganizationId()).thenReturn(7L);
        when(consumer.getClientId()).thenReturn("consumer-test");

        var response = new ManagementJwtService(encoder, new JwtProperties(), keys).issueApiConsumer(consumer);

        assertThat(response.accessToken()).isEqualTo("signed-test-token");
        assertThat(response.expiresIn()).isEqualTo(300);
    }
}
