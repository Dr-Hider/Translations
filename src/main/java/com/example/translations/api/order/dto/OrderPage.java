package com.example.translations.api.order.dto;

import java.util.List;

public record OrderPage(List<OrderSummary> orders, long total, long active, long overdue, long completed) {
}
