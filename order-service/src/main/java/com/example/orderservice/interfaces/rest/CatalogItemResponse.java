package com.example.orderservice.interfaces.rest;

import com.example.orderservice.application.CatalogQueryService;

import java.math.BigDecimal;

public record CatalogItemResponse(
        String productId,
        String name,
        BigDecimal unitPrice,
        String currency,
        int available) {

    public static CatalogItemResponse from(CatalogQueryService.CatalogItem item) {
        return new CatalogItemResponse(
                item.productId(),
                item.name(),
                item.unitPrice().amount(),
                item.unitPrice().currency(),
                item.available());
    }
}
