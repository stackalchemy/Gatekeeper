package Gatekeeper.API_management_Service.Configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

@ConfigurationProperties(prefix = "gatekeeper.security.jwt")
public class JwtProperties {
    private String issuer = "gatekeeper-api-management";
    private String managementAudience = "gatekeeper-management-api";
    private String gatewayAudience = "gatekeeper-smart-gateway";
    private String apiConsumerAudience = "gatekeeper-api-consumer";
    private String activeKeyId;
    private String privateKeyPath;
    private String publicKeyDirectory;
    private Duration accessTokenTtl = Duration.ofMinutes(15);
    private Duration apiConsumerTokenTtl = Duration.ofMinutes(5);

    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }
    public String getManagementAudience() { return managementAudience; }
    public void setManagementAudience(String managementAudience) { this.managementAudience = managementAudience; }
    public String getGatewayAudience() { return gatewayAudience; }
    public void setGatewayAudience(String gatewayAudience) { this.gatewayAudience = gatewayAudience; }
    public String getApiConsumerAudience() { return apiConsumerAudience; }
    public void setApiConsumerAudience(String apiConsumerAudience) { this.apiConsumerAudience = apiConsumerAudience; }
    public String getActiveKeyId() { return activeKeyId; }
    public void setActiveKeyId(String activeKeyId) { this.activeKeyId = activeKeyId; }
    public String getPrivateKeyPath() { return privateKeyPath; }
    public void setPrivateKeyPath(String privateKeyPath) { this.privateKeyPath = privateKeyPath; }
    public String getPublicKeyDirectory() { return publicKeyDirectory; }
    public void setPublicKeyDirectory(String publicKeyDirectory) { this.publicKeyDirectory = publicKeyDirectory; }
    public Duration getAccessTokenTtl() { return accessTokenTtl; }
    public void setAccessTokenTtl(Duration accessTokenTtl) { this.accessTokenTtl = accessTokenTtl; }
    public Duration getApiConsumerTokenTtl() { return apiConsumerTokenTtl; }
    public void setApiConsumerTokenTtl(Duration apiConsumerTokenTtl) { this.apiConsumerTokenTtl = apiConsumerTokenTtl; }
}
