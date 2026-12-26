package Gatekeeper.Smart_gateway_service.Controller;

import Gatekeeper.Smart_gateway_service.DTO.GatewayErrorResponse;
import Gatekeeper.Smart_gateway_service.Exception.BackendConnectionException;
import Gatekeeper.Smart_gateway_service.Exception.BackendDestinationRejectedException;
import Gatekeeper.Smart_gateway_service.Exception.BackendTimeoutException;
import Gatekeeper.Smart_gateway_service.Exception.ConsumerStatusUnavailableException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@RestControllerAdvice
public class GatewayExceptionHandler {
    @ExceptionHandler(BackendTimeoutException.class)
    public ResponseEntity<GatewayErrorResponse> backendTimeout() {
        return ResponseEntity.status(504).body(new GatewayErrorResponse(504, "BACKEND_TIMEOUT", "Backend request timed out", List.of()));
    }

    @ExceptionHandler(BackendConnectionException.class)
    public ResponseEntity<GatewayErrorResponse> backendUnavailable() {
        return ResponseEntity.status(502).body(new GatewayErrorResponse(502, "BACKEND_UNAVAILABLE", "Backend request failed", List.of()));
    }

    @ExceptionHandler(BackendDestinationRejectedException.class)
    public ResponseEntity<GatewayErrorResponse> destinationRejected() {
        return ResponseEntity.status(502).body(new GatewayErrorResponse(502, "BACKEND_DESTINATION_REJECTED",
                "Configured backend destination is not approved", List.of()));
    }

    @ExceptionHandler(ConsumerStatusUnavailableException.class)
    public ResponseEntity<GatewayErrorResponse> consumerStatusUnavailable() {
        return ResponseEntity.status(503).body(new GatewayErrorResponse(503, "CONSUMER_STATUS_UNAVAILABLE",
                "Consumer authorization could not be verified", List.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<GatewayErrorResponse> unexpectedFailure() {
        return ResponseEntity.status(500).body(new GatewayErrorResponse(500, "GATEWAY_ERROR", "Gateway request could not be completed", List.of()));
    }
}
