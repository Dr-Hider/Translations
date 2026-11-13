package com.example.translations.api.order.service;

import com.example.translations.api.order.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class OrderService {
    private final OrderRepository repository;

    public OrderService(OrderRepository repository) {
        this.repository = repository;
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
            throw new IllegalArgumentException("Исходный и новый переводчики должны различаться.");
        }

        repository.lockOrder(orderId);
        if (repository.removeTranslator(orderId, oldTranslator) == 0) {
            throw new IllegalArgumentException("Исходный переводчик не назначен на заказ.");
        }

        repository.addTranslator(orderId, newTranslator);
    }
}
