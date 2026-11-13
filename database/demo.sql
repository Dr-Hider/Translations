-- Загружается только при пустых предметных таблицах, в одной транзакции.
DO $$
DECLARE
    first_client bigint;
    second_client bigint;
    lead bigint;
    notary bigint;
    russian bigint;
    english bigint;
    chinese bigint;
    written bigint;
    technical bigint;
    docx bigint;
    pdf bigint;
    first_order bigint;
    second_order bigint;
    third_order bigint;
    first_translator bigint;
    second_translator bigint;
BEGIN
    LOCK TABLE public.clients, public.project_leads, public.translators, public.notaries,
        public.languages, public.translation_types, public.file_formats, public.translation_orders,
        public.order_target_languages, public.order_participants IN SHARE ROW EXCLUSIVE MODE;

    IF EXISTS (SELECT 1 FROM public.clients UNION ALL SELECT 1 FROM public.project_leads
        UNION ALL SELECT 1 FROM public.translators UNION ALL SELECT 1 FROM public.notaries
        UNION ALL SELECT 1 FROM public.languages UNION ALL SELECT 1 FROM public.translation_types
        UNION ALL SELECT 1 FROM public.file_formats UNION ALL SELECT 1 FROM public.translation_orders) THEN
        RAISE NOTICE 'Предметные таблицы уже содержат данные; загрузка примеров пропущена';
        RETURN;
    END IF;

    INSERT INTO public.clients (last_name, first_name, email, is_vip)
        VALUES ('Иванов', 'Иван', 'ivanov@example.test', false) RETURNING client_id INTO first_client;
    INSERT INTO public.clients (company_name, is_legal_entity, email)
        VALUES ('ООО «Полюс»', true, 'office@example.test') RETURNING client_id INTO second_client;
    INSERT INTO public.project_leads (last_name, first_name, email)
        VALUES ('Смирнов', 'Павел', 'lead@example.test') RETURNING lead_id INTO lead;
    INSERT INTO public.notaries (last_name, first_name)
        VALUES ('Орлова', 'Елена') RETURNING notary_id INTO notary;
    INSERT INTO public.translators (last_name, first_name, info)
        VALUES ('Соколова', 'Мария', 'Английский, немецкий') RETURNING translator_id INTO first_translator;
    INSERT INTO public.translators (last_name, first_name, info)
        VALUES ('Ким', 'Алексей', 'Китайский, английский') RETURNING translator_id INTO second_translator;
    INSERT INTO public.translators (last_name, first_name, info)
        VALUES ('Лебедева', 'Ольга', 'Английский, китайский');
    INSERT INTO public.languages (language_name) VALUES ('Русский') RETURNING language_id INTO russian;
    INSERT INTO public.languages (language_name) VALUES ('Английский') RETURNING language_id INTO english;
    INSERT INTO public.languages (language_name) VALUES ('Китайский') RETURNING language_id INTO chinese;
    INSERT INTO public.translation_types (type_name) VALUES ('Письменный') RETURNING translation_type_id INTO written;
    INSERT INTO public.translation_types (type_name) VALUES ('Технический') RETURNING translation_type_id INTO technical;
    INSERT INTO public.file_formats (format_name) VALUES ('DOCX') RETURNING format_id INTO docx;
    INSERT INTO public.file_formats (format_name) VALUES ('PDF') RETURNING format_id INTO pdf;

    INSERT INTO public.translation_orders (client_id, lead_id, notary_id, translation_type_id,
        original_language_id, input_format_id, output_format_id, words_count, planned_end_date, price, notes)
    VALUES (first_client, lead, notary, written, russian, docx, pdf, 1200,
        localtimestamp + interval '7 days', 6000, 'Договор')
    RETURNING order_id INTO first_order;

    INSERT INTO public.translation_orders (client_id, lead_id, translation_type_id, original_language_id,
        input_format_id, output_format_id, words_count, planned_end_date, price, notes)
    VALUES (second_client, lead, technical, english, pdf, docx, 6500,
        localtimestamp + interval '14 days', 32500, 'Инструкция')
    RETURNING order_id INTO second_order;

    INSERT INTO public.translation_orders (client_id, lead_id, translation_type_id, original_language_id,
        input_format_id, output_format_id, words_count, request_date, planned_end_date, price, notes)
    VALUES (first_client, lead, written, chinese, pdf, docx, 900,
        localtimestamp - interval '5 days', localtimestamp - interval '1 day', 4500, 'Справка')
    RETURNING order_id INTO third_order;

    CALL public.add_target_language(first_order, english);
    CALL public.add_target_language(second_order, russian);
    CALL public.add_target_language(third_order, russian);
    CALL public.add_translator_to_order(first_order, first_translator);
    CALL public.add_translator_to_order(second_order, second_translator);
END;
$$;
