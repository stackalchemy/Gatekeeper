package Gatekeeper.Smart_gateway_service.Service;

import java.net.InetAddress;
import java.net.UnknownHostException;

@FunctionalInterface
public interface DestinationAddressResolver {
    InetAddress[] resolve(String host) throws UnknownHostException;
}
