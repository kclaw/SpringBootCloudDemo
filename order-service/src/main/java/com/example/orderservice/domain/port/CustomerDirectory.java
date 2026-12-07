package com.example.orderservice.domain.port;

import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.CustomerId;

/**
 * Port owned by the domain. It speaks only the internal language:
 * Customer / CustomerId, never the remote DTO.
 */
public interface CustomerDirectory {

    Customer findById(CustomerId id);
}
