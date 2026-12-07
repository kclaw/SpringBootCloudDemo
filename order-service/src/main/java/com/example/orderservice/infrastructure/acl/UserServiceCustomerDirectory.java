package com.example.orderservice.infrastructure.acl;

import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.port.CustomerDirectory;
import org.springframework.stereotype.Component;

/**
 * Adapter implementing the domain port using the remote service.
 * This class + the translator together are the Anti-Corruption Layer.
 */
@Component
public class UserServiceCustomerDirectory implements CustomerDirectory {

    private final UserServiceClient client;
    private final UserAclTranslator translator;

    public UserServiceCustomerDirectory(UserServiceClient client, UserAclTranslator translator) {
        this.client = client;
        this.translator = translator;
    }

    @Override
    public Customer findById(CustomerId id) {
        return translator.translate(client.fetch(id.value()));
    }
}
