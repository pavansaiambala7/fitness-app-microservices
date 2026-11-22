package com.fitness.gateway.user;

import lombok.Data;

/**
 * Provisioning payload sent to the user service. There is no password field:
 * Keycloak owns credentials for these accounts, and the placeholder the gateway
 * used to send ("dummy@123123") gave every synced user the same known secret.
 */
@Data
public class RegisterRequest {
    private String email;
    private String keycloakId;
    private String firstName;
    private String lastName;
}
