package com.example.translations.api.order.service;

import com.example.translations.api.exception.UserMessageException;

import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.order.dto.OrderFilter;
import com.example.translations.api.order.dto.OrderPage;
import com.example.translations.api.order.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class OrderService {
    public static final int PAGE_SIZE = 30;

    private final OrderRepository repository;

    public OrderService(OrderRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderPage getPage(String search, OrderFilter filter, int page) {
        return repository.getPage(search.strip(), filter, PAGE_SIZE + 1, (long) page * PAGE_SIZE);
    }

    public List<RecordOption> getParticipants(long orderId) {
        return repository.getParticipants(orderId);
    }

    public List<Long> getTargetLanguageIds(long orderId) {
        return repository.getTargetLanguageIds(orderId);
    }

    @Transactional
    public void addTranslator(long orderId, long translatorId) {
        repository.lockOrder(orderId);
        repository.addTranslator(orderId, translatorId);
    }

    @Transactional
    public void addLanguage(long orderId, long languageId) {
        repository.lockOrder(orderId);
        repository.addLanguage(orderId, languageId);
    }

    @Transactional
    public void complete(long orderId) {
        repository.lockOrder(orderId);
        repository.complete(orderId);
    }

    @Transactional
    public void assignTranslators(long orderId, List<Long> translatorIds) {
        repository.assignTranslators(orderId, translatorIds);
    }

    @Transactional
    public void transfer(long orderId, long oldTranslator, long newTranslator) {
        if (oldTranslator == newTranslator) {
            throw new UserMessageException("Выберите другого переводчика для передачи заказа.");
        }

        repository.lockOrder(orderId);
        if (repository.removeTranslator(orderId, oldTranslator) == 0) {
            throw new UserMessageException("Этот переводчик больше не назначен на заказ. Обновите список.");
        }

        repository.addTranslator(orderId, newTranslator);
    }
}
