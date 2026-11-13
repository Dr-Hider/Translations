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
import java.util.Set;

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
    public void reopen(long orderId) {
        if (repository.reopen(orderId) == 0) {
            throw new UserMessageException("Заказ уже открыт или удалён. Обновите список.");
        }
    }

    @Transactional
    public void assignTranslators(long orderId, List<Long> translatorIds) {
        repository.assignTranslators(orderId, translatorIds);
    }

    @Transactional
    public void updateTranslators(long orderId, Set<Long> previous, Set<Long> selected) {
        repository.lockOpenOrder(orderId);
        List<Long> current = repository.getParticipants(orderId).stream().map(RecordOption::id).toList();
        checkSelection(previous, current);

        List<Long> added = selected.stream().filter(id -> !previous.contains(id)).sorted().toList();
        List<Long> removed = current.stream().filter(id -> !selected.contains(id)).toList();
        if (added.size() == 1 && removed.size() == 1) {
            replaceTranslator(orderId, removed.getFirst(), added.getFirst());
            return;
        }
        if (added.size() == 1) {
            repository.addTranslator(orderId, added.getFirst());
        } else if (!added.isEmpty()) {
            repository.assignTranslators(orderId, added);
        }
        removed.forEach(id -> repository.removeTranslator(orderId, id));
    }

    @Transactional
    public void updateLanguages(long orderId, Set<Long> previous, Set<Long> selected) {
        repository.lockOpenOrder(orderId);
        List<Long> current = repository.getTargetLanguageIds(orderId);
        checkSelection(previous, current);

        selected.stream().filter(id -> !previous.contains(id)).sorted()
                .forEach(id -> repository.addLanguage(orderId, id));
        current.stream().filter(id -> !selected.contains(id))
                .forEach(id -> repository.removeLanguage(orderId, id));
    }

    private void checkSelection(Set<Long> previous, List<Long> current) {
        if (!previous.equals(Set.copyOf(current))) {
            throw new UserMessageException("Назначения уже изменились. Откройте окно заново и проверьте список.");
        }
    }

    @Transactional
    public void transfer(long orderId, long oldTranslator, long newTranslator) {
        if (oldTranslator == newTranslator) {
            throw new UserMessageException("Выберите другого переводчика для передачи заказа.");
        }

        repository.lockOrder(orderId);
        replaceTranslator(orderId, oldTranslator, newTranslator);
    }

    private void replaceTranslator(long orderId, long oldTranslator, long newTranslator) {
        if (repository.removeTranslator(orderId, oldTranslator) == 0) {
            throw new UserMessageException("Этот переводчик больше не назначен на заказ. Обновите список.");
        }

        repository.addTranslator(orderId, newTranslator);
    }
}
