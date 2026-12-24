package Gatekeeper.API_management_Service.DTO.Routes;

import Gatekeeper.API_management_Service.Entity.RouteHeaderRule;
import Gatekeeper.API_management_Service.Entity.enums.HeaderRuleOperation;

public record HeaderRuleResponse(int executionOrder, HeaderRuleOperation operation,
                                 String headerName, String headerValue) {
    public static HeaderRuleResponse from(RouteHeaderRule rule) {
        return new HeaderRuleResponse(rule.getExecutionOrder(), rule.getOperation(), rule.getHeaderName(), rule.getHeaderValue());
    }
}
