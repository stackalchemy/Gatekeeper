package Gatekeeper.Smart_gateway_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import Gatekeeper.Smart_gateway_service.Configuration.RouteConfigurationProperties;
import Gatekeeper.Smart_gateway_service.Configuration.ConsumerStatusProperties;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({RouteConfigurationProperties.class, ConsumerStatusProperties.class})
public class SmartGatewayServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(SmartGatewayServiceApplication.class, args);
	}

}
