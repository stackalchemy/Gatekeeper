package Gatekeeper.Smart_gateway_service.DTO.Management;

public record HeaderRuleConfiguration(int executionOrder, String operation, String headerName, String headerValue) { }
