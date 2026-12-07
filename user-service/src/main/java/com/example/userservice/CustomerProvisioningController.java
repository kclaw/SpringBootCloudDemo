package com.example.userservice;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal JIT provisioning endpoint used by api-gateway for users that have no
 * {@code customer_id} claim (self-registered Keycloak users).
 *
 * <p>This path is not routed by the Ingress and the service is ClusterIP-only,
 * so it is only reachable inside the cluster. Keep it that way, and replace the
 * deterministic mapping with a persisted customer record in production.</p>
 */
@RestController
@RequestMapping("/internal/customers")
public class CustomerProvisioningController {

    private final CustomerIdProvisioner provisioner;

    public CustomerProvisioningController(CustomerIdProvisioner provisioner) {
        this.provisioner = provisioner;
    }

    @GetMapping("/by-sub/{sub}")
    public CustomerView bySubject(@PathVariable String sub) {
        return new CustomerView(sub, provisioner.customerIdFor(sub));
    }

    public record CustomerView(String sub, long customerId) { }
}
