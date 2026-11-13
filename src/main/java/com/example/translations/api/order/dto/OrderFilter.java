package com.example.translations.api.order.dto;

public enum OrderFilter {
    ALL("Все заказы", ""),
    WAITING("Ожидают назначения", "Ожидает выполнения"),
    ACTIVE("В работе", "В работе"),
    OVERDUE("Просрочены", "Просрочен"),
    COMPLETED("Завершены", "Завершён");

    private final String title;
    private final String status;

    OrderFilter(String title, String status) {
        this.title = title;
        this.status = status;
    }

    public String status() {
        return status;
    }

    @Override
    public String toString() {
        return title;
    }
}
