package Gatekeeper.API_management_Service.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
@Component
public class RouteConfigurationNotificationListener {
 private final KafkaTemplate<String,RouteConfigurationChanged> kafka; private final String topic;
 public RouteConfigurationNotificationListener(KafkaTemplate<String,RouteConfigurationChanged> kafka,@Value("${gatekeeper.route-changes-topic:gatekeeper.route-configuration.changed}") String topic){this.kafka=kafka;this.topic=topic;}
 @TransactionalEventListener(phase=TransactionPhase.AFTER_COMMIT)
 public void afterCommit(RouteConfigurationChanged event){kafka.send(topic,event.organizationId()+":"+event.routeId(),event);}
}
