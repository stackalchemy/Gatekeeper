package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Entity.ApiConsumer;

public record ProvisionedApiConsumer(ApiConsumer consumer, String clientSecret) { }
