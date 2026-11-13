-- Полная информация о заказах
CREATE OR REPLACE VIEW order_details AS
SELECT
    o.order_id,

    -- Клиент
    CASE
        WHEN c.is_legal_entity THEN c.company_name
        ELSE CONCAT_WS(' ', c.last_name, c.first_name, c.middle_name)
    END AS client_name,
    c.email AS client_email,
    c.is_vip,

    -- Руководитель проекта
    CONCAT_WS(' ', pl.last_name, pl.first_name, pl.middle_name)
        AS project_lead,

    -- Нотариус
    NULLIF(CONCAT_WS(' ', n.last_name, n.first_name, n.middle_name), '')
        AS notary,

    -- Тип перевода
    tt.type_name AS translation_type,

    -- Языки
    orig.language_name AS original_language,

    -- Целевые языки
    STRING_AGG(
        DISTINCT target.language_name,
        ', '
        ORDER BY target.language_name
    ) AS target_languages,

    -- Форматы
    input_fmt.format_name AS input_format,
    output_fmt.format_name AS output_format,

    -- Информация о заказе
    o.words_count,
    o.request_date,
    o.planned_end_date,
    o.real_end_date,
    o.is_difficult,
    o.price,
    o.notes

FROM translation_orders o

JOIN clients c
    ON c.client_id = o.client_id

JOIN project_leads pl
    ON pl.lead_id = o.lead_id

LEFT JOIN notaries n
    ON n.notary_id = o.notary_id

JOIN translation_types tt
    ON tt.translation_type_id = o.translation_type_id

JOIN languages orig
    ON orig.language_id = o.original_language_id

JOIN file_formats input_fmt
    ON input_fmt.format_id = o.input_format_id

JOIN file_formats output_fmt
    ON output_fmt.format_id = o.output_format_id

LEFT JOIN order_target_languages otl
    ON otl.order_id = o.order_id

LEFT JOIN languages target
    ON target.language_id = otl.language_id

GROUP BY
    o.order_id,
    c.client_id,
    pl.lead_id,
    n.notary_id,
    tt.translation_type_id,
    orig.language_id,
    input_fmt.format_id,
    output_fmt.format_id;

-- Статус заказов
CREATE OR REPLACE VIEW order_statuses AS
SELECT
    o.order_id,

    CASE
        WHEN o.real_end_date IS NOT NULL
            THEN 'Завершён'

        WHEN CURRENT_TIMESTAMP > o.planned_end_date
            THEN 'Просрочен'

        WHEN EXISTS (
            SELECT 1
            FROM order_participants op
            WHERE op.order_id = o.order_id
        ) THEN 'В работе'

        ELSE 'Ожидает выполнения'
    END AS status,

    o.request_date,
    o.planned_end_date,
    o.real_end_date,
    o.words_count,
    o.price,
    o.is_difficult

FROM translation_orders o;

-- Просроченные заказы
CREATE OR REPLACE VIEW overdue_orders AS
SELECT
    o.order_id,

    CASE
        WHEN c.is_legal_entity THEN c.company_name
        ELSE CONCAT_WS(
            ' ',
            c.last_name,
            c.first_name,
            c.middle_name
        )
    END AS client_name,

    CONCAT_WS(
        ' ',
        pl.last_name,
        pl.first_name,
        pl.middle_name
    ) AS project_lead,

    o.planned_end_date,

    CURRENT_TIMESTAMP - o.planned_end_date
        AS overdue_duration,

    o.words_count,
    o.price,
    o.is_difficult

FROM translation_orders o

JOIN clients c
    ON c.client_id = o.client_id

JOIN project_leads pl
    ON pl.lead_id = o.lead_id

WHERE o.real_end_date IS NULL
  AND o.planned_end_date < CURRENT_TIMESTAMP;
 
-- Нагрузка переводчиков
CREATE OR REPLACE VIEW translator_workload AS
SELECT
    t.translator_id,

    CONCAT_WS(
        ' ',
        t.last_name,
        t.first_name,
        t.middle_name
    ) AS translator_name,

    COUNT(op.order_id) AS total_orders,

    COUNT(op.order_id) FILTER (
        WHERE o.real_end_date IS NOT NULL
    ) AS completed_orders,

    COUNT(op.order_id) FILTER (
        WHERE o.real_end_date IS NULL
          AND o.planned_end_date >= CURRENT_TIMESTAMP
    ) AS active_orders,

    COUNT(op.order_id) FILTER (
        WHERE o.real_end_date IS NULL
          AND o.planned_end_date < CURRENT_TIMESTAMP
    ) AS overdue_orders,

    COALESCE(SUM(o.words_count), 0) AS total_words,

    COALESCE(
        SUM(o.words_count) FILTER (
            WHERE o.real_end_date IS NULL
        ),
        0
    ) AS active_words,

    COALESCE(SUM(o.price), 0) AS total_order_value

FROM translators t

LEFT JOIN order_participants op
    ON op.translator_id = t.translator_id

LEFT JOIN translation_orders o
    ON o.order_id = op.order_id

GROUP BY
    t.translator_id,
    t.last_name,
    t.first_name,
    t.middle_name;
	
-- Заказы и их целевые языки
CREATE OR REPLACE VIEW order_target_languages_view AS
SELECT
    o.order_id,

    CASE
        WHEN c.is_legal_entity THEN c.company_name
        ELSE CONCAT_WS(
            ' ',
            c.last_name,
            c.first_name,
            c.middle_name
        )
    END AS client_name,

    orig.language_name AS original_language,

    target.language_name AS target_language,

    o.words_count,
    o.price,
    o.request_date,
    o.planned_end_date,
    o.real_end_date

FROM translation_orders o

JOIN clients c
    ON c.client_id = o.client_id

JOIN languages orig
    ON orig.language_id = o.original_language_id

JOIN order_target_languages otl
    ON otl.order_id = o.order_id

JOIN languages target
    ON target.language_id = otl.language_id;