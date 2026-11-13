CREATE OR REPLACE PROCEDURE public.assign_translators_to_order(
    IN p_order_id bigint,
    IN p_translator_ids bigint[]
)
LANGUAGE plpgsql
AS $$
DECLARE
    translator_id bigint;
BEGIN
    IF coalesce(cardinality(p_translator_ids), 0) = 0 THEN
        RAISE EXCEPTION 'Не передан ни один переводчик';
    END IF;

    PERFORM 1 FROM public.translation_orders WHERE order_id = p_order_id FOR UPDATE;
    FOREACH translator_id IN ARRAY p_translator_ids
    LOOP
        CALL public.add_translator_to_order(p_order_id, translator_id);
    END LOOP;
END;
$$;
