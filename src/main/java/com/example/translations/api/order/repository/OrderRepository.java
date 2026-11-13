package com.example.translations.api.order.repository;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class OrderRepository {
    private final JdbcTemplate jdbc;

    public OrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void addTranslator(long orderId, long translatorId) {
        jdbc.update("CALL public.add_translator_to_order(?, ?)", orderId, translatorId);
    }

    public void addLanguage(long orderId, long languageId) {
        jdbc.update("CALL public.add_target_language(?, ?)", orderId, languageId);
    }

    public void complete(long orderId) {
        jdbc.update("CALL public.complete_translation_order(?)", orderId);
    }

    public void assignTranslators(long orderId, List<Long> translatorIds) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            var array = connection.createArrayOf("int8", translatorIds.toArray(Long[]::new));
            try (var statement = connection.prepareStatement("CALL public.assign_translators_to_order(?, ?)")) {
                statement.setLong(1, orderId);
                statement.setArray(2, array);
                statement.execute();
            } finally {
                array.free();
            }
            return null;
        });
    }

    public void lockOrder(long orderId) {
        var orders = jdbc.queryForList("SELECT order_id FROM public.translation_orders WHERE order_id = ? FOR UPDATE",
                Long.class, orderId);
        if (orders.isEmpty()) {
            throw new IllegalArgumentException("Заказ с таким ID отсутствует.");
        }
    }

    public int removeTranslator(long orderId, long translatorId) {
        return jdbc.update("DELETE FROM public.order_participants WHERE order_id = ? AND translator_id = ?",
                orderId, translatorId);
    }
}
