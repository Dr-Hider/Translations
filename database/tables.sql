-- ============================================================================
-- Лабораторная работа 1: База данных «chamber_translations» (3НФ)
-- ============================================================================

-- Удаление таблиц в порядке обратном внешним ключам

-- ----------------------------------------------------------------------------
-- 1. Таблица: Клиенты / Заказчики (Clients)
-- ----------------------------------------------------------------------------
CREATE TABLE clients (
    client_id           BIGSERIAL PRIMARY KEY,
    is_legal_entity     BOOLEAN NOT NULL DEFAULT FALSE,      -- Sign (Юридическое лицо)
    company_name        VARCHAR(150),                        -- Название компании (для юр. лиц)
    last_name           VARCHAR(50),                         -- Фамилия
    first_name          VARCHAR(50),                         -- Имя
    middle_name         VARCHAR(50),                         -- Отчество
    email               VARCHAR(100),                        -- Email
    address             VARCHAR(200),                        -- Address
    is_vip              BOOLEAN NOT NULL DEFAULT FALSE,      -- VIP
    bank_name           VARCHAR(150)                         -- Bank
);

COMMENT ON TABLE clients IS 'Справочник заказчиков';
COMMENT ON COLUMN clients.last_name IS 'Фамилия заказчика / контактного лица';
COMMENT ON COLUMN clients.first_name IS 'Имя заказчика / контактного лица';
COMMENT ON COLUMN clients.middle_name IS 'Отчество заказчика / контактного лица';

-- ----------------------------------------------------------------------------
-- 2. Таблица: Руководители проектов (Project Leads)
-- ----------------------------------------------------------------------------
CREATE TABLE project_leads (
    lead_id             BIGSERIAL PRIMARY KEY,
    last_name           VARCHAR(50) NOT NULL,                -- Фамилия
    first_name          VARCHAR(50) NOT NULL,                -- Имя
    middle_name         VARCHAR(50),                         -- Отчество
    phone               VARCHAR(20),
    email               VARCHAR(100)
);

COMMENT ON TABLE project_leads IS 'Руководители проектов (Lead)';

-- ----------------------------------------------------------------------------
-- 3. Таблица: Переводчики (Translators)
-- ----------------------------------------------------------------------------
CREATE TABLE translators (
    translator_id       BIGSERIAL PRIMARY KEY,
    last_name           VARCHAR(50) NOT NULL,                -- Фамилия
    first_name          VARCHAR(50) NOT NULL,                -- Имя
    middle_name         VARCHAR(50),                         -- Отчество
    info                TEXT                                 -- Info (Квалификация/опыт)
);

COMMENT ON TABLE translators IS 'Переводчики и исполнители (Name, Info)';

-- ----------------------------------------------------------------------------
-- 4. Таблица: Нотариусы (Notaries)
-- ----------------------------------------------------------------------------
CREATE TABLE notaries (
    notary_id           BIGSERIAL PRIMARY KEY,
    last_name           VARCHAR(50) NOT NULL,                -- Фамилия
    first_name          VARCHAR(50) NOT NULL,                -- Имя
    middle_name         VARCHAR(50)                          -- Отчество
);

COMMENT ON TABLE notaries IS 'Нотариусы (Notarius)';

-- ----------------------------------------------------------------------------
-- 5. Справочник: Языки (Languages)
-- ----------------------------------------------------------------------------
CREATE TABLE languages (
    language_id         BIGSERIAL PRIMARY KEY,
    language_name       VARCHAR(100) NOT NULL UNIQUE
);

COMMENT ON TABLE languages IS 'Справочник языков оригинала и перевода';

-- ----------------------------------------------------------------------------
-- 6. Справочник: Типы перевода (Translation Types)
-- ----------------------------------------------------------------------------
CREATE TABLE translation_types (
    translation_type_id BIGSERIAL PRIMARY KEY,
    type_name           VARCHAR(100) NOT NULL UNIQUE
);

COMMENT ON TABLE translation_types IS 'Типы перевода (Type)';

-- ----------------------------------------------------------------------------
-- 7. Справочник: Форматы документов (File Formats)
-- ----------------------------------------------------------------------------
CREATE TABLE file_formats (
    format_id           BIGSERIAL PRIMARY KEY,
    format_name         VARCHAR(50) NOT NULL UNIQUE
);

COMMENT ON TABLE file_formats IS 'Форматы файлов (InputFormat, OutputFormat)';

-- ----------------------------------------------------------------------------
-- 8. Основная таблица: Заказы на перевод (Translation Orders)
-- ----------------------------------------------------------------------------
CREATE TABLE translation_orders (
    order_id             BIGSERIAL PRIMARY KEY,              -- TranslateID
    client_id            BIGINT NOT NULL,                    -- Requester
    lead_id              BIGINT NOT NULL,                    -- Lead
    notary_id            BIGINT,                             -- Notarius
    translation_type_id  BIGINT NOT NULL,                    -- Type
    original_language_id BIGINT NOT NULL,                    -- OriginalLanguage
    input_format_id      BIGINT NOT NULL,                    -- InputFormat
    output_format_id     BIGINT NOT NULL,                    -- OutputFormat
    words_count          INTEGER NOT NULL CHECK (words_count >= 0), -- Words
    request_date         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, -- RequestDate
    planned_end_date     TIMESTAMP NOT NULL,                 -- PlannedEndDate
    real_end_date        TIMESTAMP,                          -- RealEndDate
    is_difficult         BOOLEAN NOT NULL DEFAULT FALSE,     -- Difficult
    price                NUMERIC(12, 2) NOT NULL CHECK (price >= 0), -- Price
    notes                TEXT,                               -- Notes

    CONSTRAINT fk_orders_client 
        FOREIGN KEY (client_id) REFERENCES clients(client_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_orders_lead 
        FOREIGN KEY (lead_id) REFERENCES project_leads(lead_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_orders_notary 
        FOREIGN KEY (notary_id) REFERENCES notaries(notary_id) 
        ON UPDATE CASCADE ON DELETE SET NULL,

    CONSTRAINT fk_orders_type 
        FOREIGN KEY (translation_type_id) REFERENCES translation_types(translation_type_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_orders_orig_lang 
        FOREIGN KEY (original_language_id) REFERENCES languages(language_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_orders_input_fmt 
        FOREIGN KEY (input_format_id) REFERENCES file_formats(format_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT fk_orders_output_fmt 
        FOREIGN KEY (output_format_id) REFERENCES file_formats(format_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT chk_order_dates 
        CHECK (planned_end_date >= request_date)
);

COMMENT ON TABLE translation_orders IS 'Заказы на перевод (TranslateID)';

-- ----------------------------------------------------------------------------
-- 9. Связующая таблица: Целевые языки (Order Target Languages)
--    Устранение связи M:M (Заказ <-> Языки)
-- ----------------------------------------------------------------------------
CREATE TABLE order_target_languages (
    order_target_lang_id BIGSERIAL PRIMARY KEY,
    order_id             BIGINT NOT NULL,
    language_id          BIGINT NOT NULL,

    CONSTRAINT fk_otl_order 
        FOREIGN KEY (order_id) REFERENCES translation_orders(order_id) 
        ON UPDATE CASCADE ON DELETE CASCADE,

    CONSTRAINT fk_otl_language 
        FOREIGN KEY (language_id) REFERENCES languages(language_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT uq_order_language 
        UNIQUE (order_id, language_id)
);

-- ----------------------------------------------------------------------------
-- 10. Связующая таблица: Участники заказа (Order Participants)
--     Устранение связи M:M (Заказ <-> Переводчики)
-- ----------------------------------------------------------------------------
CREATE TABLE order_participants (
    participant_id       BIGSERIAL PRIMARY KEY,
    order_id             BIGINT NOT NULL,
    translator_id        BIGINT NOT NULL,

    CONSTRAINT fk_op_order 
        FOREIGN KEY (order_id) REFERENCES translation_orders(order_id) 
        ON UPDATE CASCADE ON DELETE CASCADE,

    CONSTRAINT fk_op_translator 
        FOREIGN KEY (translator_id) REFERENCES translators(translator_id) 
        ON UPDATE CASCADE ON DELETE RESTRICT,

    CONSTRAINT uq_order_translator 
        UNIQUE (order_id, translator_id)
);

-- ----------------------------------------------------------------------------
-- Индексы внешних ключей
-- ----------------------------------------------------------------------------
CREATE INDEX idx_orders_client_id ON translation_orders(client_id);
CREATE INDEX idx_orders_lead_id ON translation_orders(lead_id);
CREATE INDEX idx_orders_notary_id ON translation_orders(notary_id);
CREATE INDEX idx_otl_order_id ON order_target_languages(order_id);
CREATE INDEX idx_op_order_id ON order_participants(order_id);