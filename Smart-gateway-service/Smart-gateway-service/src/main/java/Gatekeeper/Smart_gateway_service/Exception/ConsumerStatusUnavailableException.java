package Gatekeeper.Smart_gateway_service.Exception;

public class ConsumerStatusUnavailableException extends RuntimeException {
    public ConsumerStatusUnavailableException(Throwable cause) {
        super("Consumer status could not be verified", cause);
    }
}
