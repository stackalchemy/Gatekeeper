package Gatekeeper.Smart_gateway_service.Exception;

public class ManagementServiceException extends RuntimeException {
    public ManagementServiceException(String message) { super(message); }
    public ManagementServiceException(String message, Throwable cause) { super(message, cause); }
}
