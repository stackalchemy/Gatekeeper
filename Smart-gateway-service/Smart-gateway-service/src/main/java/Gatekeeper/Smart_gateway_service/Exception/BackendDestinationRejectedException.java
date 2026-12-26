package Gatekeeper.Smart_gateway_service.Exception;

public class BackendDestinationRejectedException extends RuntimeException {
    public BackendDestinationRejectedException() {
        super("Backend destination is not approved");
    }

    public BackendDestinationRejectedException(Throwable cause) {
        super("Backend destination is not approved", cause);
    }
}
