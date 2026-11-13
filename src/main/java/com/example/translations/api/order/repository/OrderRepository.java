package com.example.translations.api.order.repository;

import com.example.translations.api.exception.UserMessageException;

import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.order.dto.OrderFilter;
import com.example.translations.api.order.dto.OrderPage;
import com.example.translations.api.order.dto.OrderSummary;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.time.Duration;
import java.time.LocalDateTime;

@Repository
public class OrderRepository {
    private final JdbcTemplate jdbc;

    public OrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public OrderPage getPage(String search, OrderFilter filter, int limit, long offset) {
        List<OrderSummary> orders = jdbc.query("""
                SELECT d.order_id, d.client_name, d.original_language, d.target_languages, s.status,
                       d.planned_end_date, d.price, d.is_difficult, d.notes,
                       floor(extract(epoch FROM o.overdue_duration))::bigint AS overdue_seconds
                FROM public.order_details d JOIN public.order_statuses s USING (order_id)
                LEFT JOIN public.overdue_orders o USING (order_id)
                WHERE (? = '' OR s.status = ?)
                  AND strpos(lower(concat_ws(' ', d.order_id, d.client_name, d.original_language,
                      d.target_languages, d.notes)), lower(?)) > 0
                ORDER BY CASE WHEN ? THEN o.overdue_duration END DESC NULLS LAST, d.order_id DESC
                LIMIT ? OFFSET ?
                """, (row, index) -> {
                    Long overdueSeconds = row.getObject("overdue_seconds", Long.class);
                    return new OrderSummary(row.getLong("order_id"), row.getString("client_name"),
                            row.getString("original_language"), row.getString("target_languages"), row.getString("status"),
                            row.getObject("planned_end_date", LocalDateTime.class), row.getBigDecimal("price"),
                            row.getBoolean("is_difficult"), row.getString("notes"),
                            overdueSeconds == null ? null : Duration.ofSeconds(overdueSeconds));
                }, filter.status(), filter.status(), search, filter == OrderFilter.OVERDUE, limit, offset);

        return jdbc.queryForObject("""
                SELECT count(*), count(*) FILTER (WHERE status = 'В работе'),
                       count(*) FILTER (WHERE status = 'Просрочен'), count(*) FILTER (WHERE status = 'Завершён')
                FROM public.order_statuses
                """, (row, index) -> new OrderPage(orders, row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4)));
    }

    public List<RecordOption> getParticipants(long orderId) {
        return jdbc.query("""
                SELECT t.translator_id, concat_ws(' ', t.last_name, t.first_name, t.middle_name)
                FROM public.order_participants p JOIN public.translators t USING (translator_id)
                WHERE p.order_id = ?
                ORDER BY 2, 1
                """, (row, index) -> new RecordOption(row.getLong(1), row.getString(2)), orderId);
    }

    public List<Long> getTargetLanguageIds(long orderId) {
        return jdbc.queryForList("SELECT language_id FROM public.order_target_languages WHERE order_id = ?",
                Long.class, orderId);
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

    public int reopen(long orderId) {
        return jdbc.update("""
                UPDATE public.translation_orders
                SET real_end_date = NULL
                WHERE order_id = ? AND real_end_date IS NOT NULL
                """, orderId);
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
        lockOrderForChange(orderId, false);
    }

    public void lockOpenOrder(long orderId) {
        lockOrderForChange(orderId, true);
    }

    private void lockOrderForChange(long orderId, boolean mustBeOpen) {
        var orders = jdbc.queryForList("""
                SELECT real_end_date IS NULL FROM public.translation_orders WHERE order_id = ? FOR UPDATE
                """, Boolean.class, orderId);
        if (orders.isEmpty()) {
            throw new UserMessageException("Заказ больше не доступен. Обновите список.");
        }
        if (mustBeOpen && !orders.getFirst()) {
            throw new UserMessageException("Заказ уже завершён. Обновите список, чтобы увидеть его состояние.");
        }
    }

    public int removeTranslator(long orderId, long translatorId) {
        return jdbc.update("DELETE FROM public.order_participants WHERE order_id = ? AND translator_id = ?",
                orderId, translatorId);
    }

    public int removeLanguage(long orderId, long languageId) {
        return jdbc.update("DELETE FROM public.order_target_languages WHERE order_id = ? AND language_id = ?",
                orderId, languageId);
    }
}
