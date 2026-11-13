package com.example.translations.api.order.dto;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

public record OrderSummary(long id, String client, String originalLanguage, String targetLanguages,
                           String status, LocalDateTime deadline, BigDecimal price, boolean difficult, String notes,
                           Duration overdueBy) {
}
