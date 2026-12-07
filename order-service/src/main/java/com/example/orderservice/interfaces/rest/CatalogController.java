package com.example.orderservice.interfaces.rest;

import com.example.orderservice.application.CatalogQueryService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Read-only catalog view. The gateway exposes it as /api/catalog.
 */
@RestController
@RequestMapping("/catalog")
public class CatalogController {

    private final CatalogQueryService catalog;

    public CatalogController(CatalogQueryService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SCOPE_catalog.read')")
    public List<CatalogItemResponse> list() {
        return catalog.findAll().stream()
                .map(CatalogItemResponse::from)
                .toList();
    }
}
