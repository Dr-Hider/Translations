-- Добавление переводчика к заказу
CREATE OR REPLACE PROCEDURE add_translator_to_order(
    IN p_order_id BIGINT,
    IN p_translator_id BIGINT
)
LANGUAGE plpgsql
AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
    ) THEN
        RAISE EXCEPTION 'Заказ с ID % не существует', p_order_id;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
          AND real_end_date IS NOT NULL
    ) THEN
        RAISE EXCEPTION 'Невозможно назначить переводчика: заказ % уже завершён', p_order_id;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM translators
        WHERE translator_id = p_translator_id
    ) THEN
        RAISE EXCEPTION 'Переводчик с ID % не существует', p_translator_id;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM order_participants
        WHERE order_id = p_order_id
          AND translator_id = p_translator_id
    ) THEN
        RAISE EXCEPTION
            'Переводчик % уже назначен на заказ %',
            p_translator_id,
            p_order_id;
    END IF;

    INSERT INTO order_participants (
        order_id,
        translator_id
    )
    VALUES (
        p_order_id,
        p_translator_id
    );
END;
$$;

-- Добавление целевого языка к заказу
CREATE OR REPLACE PROCEDURE add_target_language(
    IN p_order_id BIGINT,
    IN p_language_id BIGINT
)
LANGUAGE plpgsql
AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
    ) THEN
        RAISE EXCEPTION 'Заказ с ID % не существует', p_order_id;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
          AND real_end_date IS NOT NULL
    ) THEN
        RAISE EXCEPTION 'Невозможно добавить язык: заказ % уже завершён', p_order_id;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM languages
        WHERE language_id = p_language_id
    ) THEN
        RAISE EXCEPTION 'Язык с ID % не существует', p_language_id;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
          AND original_language_id = p_language_id
    ) THEN
        RAISE EXCEPTION 'Целевой язык не может совпадать с языком оригинала заказа %', p_order_id;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM order_target_languages
        WHERE order_id = p_order_id
          AND language_id = p_language_id
    ) THEN
        RAISE EXCEPTION
            'Язык % уже добавлен к заказу %',
            p_language_id,
            p_order_id;
    END IF;

    INSERT INTO order_target_languages (
        order_id,
        language_id
    )
    VALUES (
        p_order_id,
        p_language_id
    );
END;
$$;

-- Завершение заказа
CREATE OR REPLACE PROCEDURE complete_translation_order(
    IN p_order_id BIGINT
)
LANGUAGE plpgsql
AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
    ) THEN
        RAISE EXCEPTION 'Заказ с ID % не существует', p_order_id;
    END IF;

    IF EXISTS (
        SELECT 1
        FROM translation_orders
        WHERE order_id = p_order_id
          AND real_end_date IS NOT NULL
    ) THEN
        RAISE EXCEPTION 'Заказ % уже завершён', p_order_id;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM order_participants
        WHERE order_id = p_order_id
    ) THEN
        RAISE EXCEPTION
            'Невозможно завершить заказ %: не назначен переводчик',
            p_order_id;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM order_target_languages
        WHERE order_id = p_order_id
    ) THEN
        RAISE EXCEPTION
            'Невозможно завершить заказ %: не назначен ни один целевой язык',
            p_order_id;
    END IF;

    UPDATE translation_orders
    SET real_end_date = CURRENT_TIMESTAMP
    WHERE order_id = p_order_id;
END;
$$;