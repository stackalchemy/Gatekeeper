package Gatekeeper.API_management_Service;

import Gatekeeper.API_management_Service.Entity.*;
import Gatekeeper.API_management_Service.Entity.enums.*;
import Gatekeeper.API_management_Service.Repository.*;
import Gatekeeper.API_management_Service.Service.ApiRouteService;
import Gatekeeper.API_management_Service.Service.RouteConfigurationChanged;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PhaseCManagementApiSecurityTest {
    @Autowired MockMvc mvc; @Autowired ManagementRoleRepository roles;
    @Autowired ManagementUserRepository users; @Autowired OrganizationRepository organizations;
    @Autowired PasswordEncoder passwordEncoder; @Autowired ApiRouteService routes;
    @Autowired JwtEncoder jwtEncoder; @Autowired JwtDecoder jwtDecoder;
    @MockitoBean KafkaTemplate<String, RouteConfigurationChanged> kafka;

    @DynamicPropertySource static void jwtKeys(DynamicPropertyRegistry registry) { TestJwtKeys.register(registry); }

    @BeforeEach void kafkaMock(){when(kafka.send(any(String.class),any(String.class),any(RouteConfigurationChanged.class))).thenReturn(null);}

    @Test void issuesRs256TokenAndPublishesOnlyPublicJwks() throws Exception {
        String username=unique("platform"); createUser(null,ManagementRoleCode.PLATFORM_ADMIN,username,"correct horse battery staple");
        String token=login(username,"correct horse battery staple");
        mvc.perform(get("/api/v1/auth/jwks.json")).andExpect(status().isOk()).andExpect(jsonPath("$.keys[0].kid").value("test-kid"))
                .andExpect(jsonPath("$.keys[0].kty").value("RSA")).andExpect(jsonPath("$.keys[0].d").doesNotExist());
        mvc.perform(get("/api/v1/organizations").header("Authorization","Bearer "+token)).andExpect(status().isOk());
    }

    @Test void rejectsBadCredentialsAndUnauthenticatedManagementRequests() throws Exception {
        String username=unique("platform"); createUser(null,ManagementRoleCode.PLATFORM_ADMIN,username,"correct horse battery staple");
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(username,"wrong password")))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid credentials"));
        mvc.perform(get("/api/v1/organizations")).andExpect(status().isUnauthorized());
    }

    @Test void tenantTokenCannotReadAnotherOrganizationsRecordOrRoutes() throws Exception {
        Organization own=createOrganization("own"); Organization other=createOrganization("other");
        String username=unique("tenant"); createUser(own,ManagementRoleCode.TENANT_ADMIN,username,"correct horse battery staple");
        String token=login(username,"correct horse battery staple");
        mvc.perform(get("/api/v1/organizations/"+own.getId()).header("Authorization","Bearer "+token)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/organizations/"+other.getId()).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/organizations/"+other.getId()+"/routes").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
    }

    @Test void platformCanProvisionTenantAdminWithoutReturningCredentials() throws Exception {
        ManagementUser platform=createUser(null,ManagementRoleCode.PLATFORM_ADMIN,unique("platform"),"correct horse battery staple");
        String token=login(platform.getUsername(),"correct horse battery staple");
        String slug="org-"+UUID.randomUUID().toString().replace("-","").substring(0,12);
        String organizationResponse=mvc.perform(post("/api/v1/organizations").header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Provisioned Org\",\"slug\":\""+slug+"\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long organizationId=Long.valueOf(java.util.regex.Pattern.compile("\\\"id\\\":(\\d+)").matcher(organizationResponse).results().findFirst().orElseThrow().group(1));
        mvc.perform(post("/api/v1/management-users/organizations/"+organizationId+"/tenant-admins")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(unique("tenant"),"correct horse battery staple")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("TENANT_ADMIN"))
                .andExpect(jsonPath("$.organizationId").value(organizationId)).andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(post("/api/v1/management-users/organizations/"+organizationId+"/tenant-admins")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(unique("tenant"),"correct horse battery staple")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Organization already has a tenant administrator"));
    }

    @Test void routeRestLifecycleWritesVersionsAndRetainsHistoryAfterDelete() throws Exception {
        Organization organization=createOrganization("lifecycle"); ManagementUser platform=createUser(null,ManagementRoleCode.PLATFORM_ADMIN,unique("platform"),"correct horse battery staple");
        String token=login(platform.getUsername(),"correct horse battery staple"); String path="/api/v1/organizations/"+organization.getId()+"/routes";
        String create="{\"routeId\":\"rest-route\",\"name\":\"REST route\",\"pathPattern\":\"/rest\",\"targetBaseUrl\":\"https://upstream.test\",\"requestsPerMinute\":10,\"responseTimeoutMs\":1000,\"idempotencyEnabled\":false,\"allowedMethods\":[\"get\"]}";
        mvc.perform(post(path).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.configurationVersion").value(1));
        String update="{\"routeId\":\"rest-route\",\"name\":\"Updated REST route\",\"pathPattern\":\"/rest\",\"targetBaseUrl\":\"https://upstream.test\",\"requestsPerMinute\":12,\"responseTimeoutMs\":1000,\"idempotencyEnabled\":false,\"allowedMethods\":[\"GET\"]}";
        mvc.perform(put(path+"/rest-route").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk()).andExpect(jsonPath("$.configurationVersion").value(2));
        mvc.perform(post(path+"/rest-route/activate").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.configurationVersion").value(3));
        mvc.perform(delete(path+"/rest-route").header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
        mvc.perform(get(path+"/rest-route/versions").header("Authorization","Bearer "+token)).andExpect(status().isOk())
                .andExpect(jsonPath("$[3].changeType").value("DELETED")).andExpect(jsonPath("$[3].versionNumber").value(4));
    }

    @Test void decoderRejectsAnOtherwiseValidTokenWithWrongAudience() {
        Instant now=Instant.now(); JwtClaimsSet claims=JwtClaimsSet.builder().issuer("gatekeeper-test-issuer").audience(List.of("wrong-audience"))
                .subject("test-subject").issuedAt(now).expiresAt(now.plusSeconds(60)).claim("role","PLATFORM_ADMIN").build();
        String token=jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).keyId("test-kid").build(),claims)).getTokenValue();
        assertThatThrownBy(()->jwtDecoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test void gatewayClientCredentialsIssueReadOnlyActiveConfigurationToken() throws Exception {
        Organization organization=createOrganization("gateway");
        ManagementUser platform=createUser(null,ManagementRoleCode.PLATFORM_ADMIN,unique("platform"),"correct horse battery staple");
        routes.create(platform,organization.getId(),"inactive","Inactive","/inactive","https://upstream.test","",20,1000,false,List.of("GET"),List.of());
        ApiRoute active=routes.create(platform,organization.getId(),"active","Active","/active","https://upstream.test","",20,1000,false,List.of("GET"),List.of());
        routes.setActive(platform,organization.getId(),active.getRouteId(),true);
        String clientId=unique("gateway"); createUser(null,ManagementRoleCode.GATEWAY_SERVICE,clientId,"G".repeat(40));
        String token=gatewayToken(clientId,"G".repeat(40));
        mvc.perform(get("/api/v1/gateway/configurations/"+organization.getId()+"/routes").header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].routeId").value("active")).andExpect(jsonPath("$[1]").doesNotExist());
        mvc.perform(post("/api/v1/organizations/"+organization.getId()+"/routes").header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"routeId\":\"blocked\",\"name\":\"Blocked\",\"pathPattern\":\"/blocked\",\"targetBaseUrl\":\"https://upstream.test\",\"requestsPerMinute\":1,\"responseTimeoutMs\":1000,\"idempotencyEnabled\":false,\"allowedMethods\":[\"GET\"]}" )).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody(clientId,"G".repeat(40))))
                .andExpect(status().isUnauthorized());
    }

    @Test void apiConsumerGetsSeparateShortLivedTokenAndCannotUseManagementAudience() throws Exception {
        Organization organization=createOrganization("consumer");
        String platformPassword=randomSecret();
        ManagementUser platform=createUser(null,ManagementRoleCode.PLATFORM_ADMIN,unique("platform"),platformPassword);
        String managementToken=login(platform.getUsername(),platformPassword);
        String clientId=unique("consumer");
        String provisioned=mvc.perform(post("/api/v1/organizations/"+organization.getId()+"/api-consumers")
                .header("Authorization","Bearer "+managementToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+clientId+"\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.clientSecret").isNotEmpty())
                .andExpect(jsonPath("$.secretHash").doesNotExist()).andReturn().getResponse().getContentAsString();
        java.util.regex.Matcher secretMatcher=java.util.regex.Pattern.compile("\\\"clientSecret\\\":\\\"([^\\\"]+)\\\"").matcher(provisioned);
        assertThat(secretMatcher.find()).isTrue();
        String clientSecret=secretMatcher.group(1);
        String tokenResponse=mvc.perform(post("/api/v1/auth/api-client-token").contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+clientId+"\",\"clientSecret\":\""+clientSecret+"\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String apiToken=accessToken(tokenResponse);
        com.nimbusds.jwt.SignedJWT parsed=com.nimbusds.jwt.SignedJWT.parse(apiToken);
        assertThat(parsed.verify(new com.nimbusds.jose.crypto.RSASSAVerifier(TestJwtKeys.publicKey()))).isTrue();
        assertThat(parsed.getJWTClaimsSet().getAudience()).containsExactly("gatekeeper-test-api-consumer");
        assertThat(parsed.getJWTClaimsSet().getClaim("role")).isEqualTo("API_CONSUMER");
        assertThat(parsed.getJWTClaimsSet().getClaim("token_use")).isEqualTo("api_consumer");
        assertThat(((Number)parsed.getJWTClaimsSet().getClaim("organization_id")).longValue()).isEqualTo(organization.getId());
        assertThatThrownBy(()->jwtDecoder.decode(apiToken)).isInstanceOf(JwtException.class);
        mvc.perform(post("/api/v1/auth/api-client-token").contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+clientId+"\",\"clientSecret\":\"wrong-secret\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/organizations/"+organization.getId()+"/api-consumers/"+clientId+"/enabled")
                .header("Authorization","Bearer "+managementToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}" )).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/api-client-token").contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+clientId+"\",\"clientSecret\":\""+clientSecret+"\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test void tenantAdminCanProvisionConsumerOnlyForOwnOrganization() throws Exception {
        Organization own=createOrganization("consumer-own"); Organization other=createOrganization("consumer-other");
        String tenantPassword=randomSecret();
        ManagementUser tenant=createUser(own,ManagementRoleCode.TENANT_ADMIN,unique("tenant"),tenantPassword);
        String token=login(tenant.getUsername(),tenantPassword);
        mvc.perform(post("/api/v1/organizations/"+own.getId()+"/api-consumers")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+unique("consumer")+"\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.organizationId").value(own.getId()));
        mvc.perform(post("/api/v1/organizations/"+other.getId()+"/api-consumers")
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+unique("consumer")+"\"}"))
                .andExpect(status().isForbidden());
    }

    private String login(String username,String password) throws Exception {
        String response=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(username,password))).andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer")).andReturn().getResponse().getContentAsString();
        return accessToken(response);
    }

    private String gatewayToken(String clientId,String secret) throws Exception {
        String response=mvc.perform(post("/api/v1/auth/gateway-token").contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\""+clientId+"\",\"clientSecret\":\""+secret+"\"}")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(); return accessToken(response);
    }

    private Organization createOrganization(String prefix){Organization organization=organizations.saveAndFlush(new Organization(prefix+unique("org"),prefix+UUID.randomUUID().toString().replace("-","")));organization.activate();return organizations.saveAndFlush(organization);}
    private ManagementUser createUser(Organization organization,ManagementRoleCode code,String username,String secret){ManagementRole role=roles.findByCode(code).orElseGet(()->roles.saveAndFlush(new ManagementRole(code,code.name())));return users.saveAndFlush(new ManagementUser(organization,role,username,passwordEncoder.encode(secret)));}
    private String unique(String prefix){return prefix+UUID.randomUUID().toString().replace("-","").substring(0,16);}
    private String randomSecret(){return UUID.randomUUID().toString()+UUID.randomUUID().toString();}
    private String loginBody(String username,String password){return "{\"username\":\""+username+"\",\"password\":\""+password+"\"}";}
    private String accessToken(String json){java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"").matcher(json);if(!matcher.find())throw new AssertionError("Access token response is missing accessToken");return matcher.group(1);}
}
