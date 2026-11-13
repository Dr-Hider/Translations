package com.example.translations.api.data.entity;

public enum Relation {
    ORDERS("translation_orders", "Заказы", "order_id"),
    TARGETS("order_target_languages", "Языки заказов", "order_target_lang_id"),
    PARTICIPANTS("order_participants", "Участники заказов", "participant_id"),
    CLIENTS("clients", "Заказчики", "client_id"),
    LEADS("project_leads", "Руководители", "lead_id"),
    TRANSLATORS("translators", "Переводчики", "translator_id"),
    NOTARIES("notaries", "Нотариусы", "notary_id"),
    LANGUAGES("languages", "Языки", "language_id"),
    TYPES("translation_types", "Виды перевода", "translation_type_id"),
    FORMATS("file_formats", "Форматы файлов", "format_id"),
    DETAILS("order_details", "Карточки заказов", "order_id", false),
    STATUSES("order_statuses", "Статусы заказов", "order_id", false),
    OVERDUE("overdue_orders", "Просроченные заказы", "order_id", false),
    WORKLOAD("translator_workload", "Нагрузка переводчиков", "translator_id", false),
    TARGET_REPORT("order_target_languages_view", "Заказы и языки перевода", "order_id", false),
    DML("audit", "dml_log", "Изменения данных", "event_id", false),
    DDL("audit", "ddl_log", "Изменения структуры", "event_id", false);

    private final String schema;
    private final String table;
    private final String title;
    private final String key;
    private final boolean editable;

    Relation(String table, String title, String key) {
        this(table, title, key, true);
    }

    Relation(String table, String title, String key, boolean editable) {
        this("public", table, title, key, editable);
    }

    Relation(String schema, String table, String title, String key, boolean editable) {
        this.schema = schema;
        this.table = table;
        this.title = title;
        this.key = key;
        this.editable = editable;
    }

    public String schema() {
        return schema;
    }

    public String table() {
        return table;
    }

    public String qualifiedName() {
        return schema + "." + table;
    }

    public String key() {
        return key;
    }

    public boolean editable() {
        return editable;
    }

    @Override
    public String toString() {
        return title;
    }
}
