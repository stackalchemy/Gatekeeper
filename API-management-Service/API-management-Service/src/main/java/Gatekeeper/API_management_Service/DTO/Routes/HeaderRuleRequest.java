package Gatekeeper.API_management_Service.DTO.Routes;

import Gatekeeper.API_management_Service.Entity.enums.HeaderRuleOperation;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record HeaderRuleRequest(
        @NotNull HeaderRuleOperation operation,
        @NotBlank @Size(max = 255) @Pattern(regexp = "^[!#$%&'*+.^_\\x60|~0-9A-Za-z-]+$") String headerName,
        @Size(max = 8192) String headerValue) {
    @AssertTrue(message = "ADD requires a nonblank value; REMOVE must not have a value")
    public boolean isValueValid() {
        return operation == null || (operation == HeaderRuleOperation.ADD
                ? headerValue != null && !headerValue.isBlank() : headerValue == null);
    }
}
