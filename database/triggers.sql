-- Перевод на более чем 5000 слов автоматически считается сложным
CREATE OR REPLACE FUNCTION set_order_difficulty()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.words_count > 5000 THEN
        NEW.is_difficult := true;
    ELSIF NEW.is_difficult IS NULL THEN
        NEW.is_difficult := false;
    END IF;

    RETURN NEW;
END;
$$;


CREATE OR REPLACE TRIGGER trg_set_order_difficulty
BEFORE INSERT OR UPDATE OF words_count, is_difficult
ON translation_orders
FOR EACH ROW
EXECUTE FUNCTION set_order_difficulty();

-- Плановая дата окончания не может быть раньше даты запроса
CREATE OR REPLACE FUNCTION check_order_dates()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.planned_end_date < NEW.request_date THEN
        RAISE EXCEPTION
            'Плановая дата окончания (%) не может быть раньше даты запроса (%)',
            NEW.planned_end_date,
            NEW.request_date;
    END IF;

    IF NEW.real_end_date IS NOT NULL
       AND NEW.real_end_date < NEW.request_date THEN
        RAISE EXCEPTION
            'Фактическая дата окончания (%) не может быть раньше даты запроса (%)',
            NEW.real_end_date,
            NEW.request_date;
    END IF;

    RETURN NEW;
END;
$$;


CREATE OR REPLACE TRIGGER trg_check_order_dates
BEFORE INSERT OR UPDATE OF request_date, planned_end_date, real_end_date
ON translation_orders
FOR EACH ROW
EXECUTE FUNCTION check_order_dates();

-- Язык перевода не может совпадать с языком оригинала
CREATE OR REPLACE FUNCTION check_target_language()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    original_lang_id BIGINT;
BEGIN
    SELECT original_language_id
    INTO original_lang_id
    FROM translation_orders
    WHERE order_id = NEW.order_id;

    IF NEW.language_id = original_lang_id THEN
        RAISE EXCEPTION
            'Язык перевода не может совпадать с языком оригинала';
    END IF;

    RETURN NEW;
END;
$$;


CREATE OR REPLACE TRIGGER trg_check_target_language
BEFORE INSERT OR UPDATE OF language_id, order_id
ON order_target_languages
FOR EACH ROW
EXECUTE FUNCTION check_target_language();

-- Язык оригинала не может совпадать с уже добавленными целевыми языками заказа
CREATE OR REPLACE FUNCTION check_original_language()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM order_target_languages
        WHERE order_id = NEW.order_id
          AND language_id = NEW.original_language_id
    ) THEN
        RAISE EXCEPTION
            'Язык оригинала не может совпадать с уже добавленным языком перевода заказа';
    END IF;

    RETURN NEW;
END;
$$;


CREATE OR REPLACE TRIGGER trg_check_original_language
BEFORE UPDATE OF original_language_id
ON translation_orders
FOR EACH ROW
EXECUTE FUNCTION check_original_language();