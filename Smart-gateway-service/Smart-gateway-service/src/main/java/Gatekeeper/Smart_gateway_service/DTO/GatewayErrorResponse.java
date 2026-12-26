package Gatekeeper.Smart_gateway_service.DTO;

import java.util.List;

public record GatewayErrorResponse(int status, String code, String message, List<String> allowedMethods) { }
