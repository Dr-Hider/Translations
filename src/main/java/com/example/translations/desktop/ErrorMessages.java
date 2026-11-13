package com.example.translations.desktop;

import com.example.translations.api.exception.UserMessageException;
import org.postgresql.util.PSQLException;
import org.springframework.dao.EmptyResultDataAccessException;

import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.sql.SQLException;
import java.util.Locale;

final class ErrorMessages {
    private ErrorMessages() {
    }

    static String message(Throwable failure, String fallback) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UserMessageException) {
                return cause.getMessage();
            }
            if (cause instanceof SQLException sql) {
                return databaseMessage(sql, fallback);
            }
            if (cause instanceof EmptyResultDataAccessException) {
                return "Запись больше не доступна. Обновите список.";
            }
            if (cause instanceof FileAlreadyExistsException) {
                return "Файл с таким именем уже существует. Выберите другое имя.";
            }
            if (cause instanceof AccessDeniedException) {
                return "Нет доступа к выбранной папке или файлу. Проверьте разрешения или выберите другое место.";
            }
        }
        return fallback;
    }

    private static String databaseMessage(SQLException sql, String fallback) {
        String state = sql.getSQLState();
        if (state == null) {
            return fallback;
        }
        if (state.startsWith("08") || "57P01".equals(state) || "57P03".equals(state)) {
            return "Не удалось связаться с сервером. Попробуйте снова. Если проблема повторится, обратитесь к администратору.";
        }
        return switch (state) {
            case "28P01" -> "Пароль не подошёл. Проверьте пароль и выбранный профиль.";
            case "28000", "42501" -> "У вашего профиля нет доступа к этому действию. Обратитесь к администратору.";
            case "23502" -> "Заполните обязательные поля и попробуйте ещё раз.";
            case "23503" -> "Запись связана с другими данными или была удалена. Проверьте связанные записи и обновите список.";
            case "23505" -> duplicateMessage(sql);
            case "23514" -> checkMessage(sql);
            case "22001" -> "Один из текстов слишком длинный. Сократите его и повторите сохранение.";
            case "22003" -> "Одно из чисел слишком большое. Проверьте введённые значения.";
            case "22007", "22008" -> "Проверьте дату и время. Убедитесь, что указали существующую дату.";
            case "40001", "40P01" -> "Запись одновременно изменил другой сотрудник. Обновите список и попробуйте снова.";
            case "P0001" -> orderMessage(sql, fallback);
            default -> fallback;
        };
    }

    private static String duplicateMessage(SQLException sql) {
        return switch (constraint(sql)) {
            case "uq_order_language" -> "Этот язык уже добавлен к заказу. Выберите другой язык.";
            case "uq_order_translator" -> "Этот переводчик уже назначен на заказ.";
            case "languages_language_name_key", "translation_types_type_name_key", "file_formats_format_name_key" ->
                    "Запись с таким названием уже есть. Укажите другое название.";
            default -> "Такая запись уже существует. Проверьте введённые данные.";
        };
    }

    private static String checkMessage(SQLException sql) {
        return switch (constraint(sql)) {
            case "chk_order_dates" -> "Плановый срок не может быть раньше даты запроса. Проверьте обе даты.";
            case "translation_orders_price_check" -> "Стоимость не может быть отрицательной.";
            case "translation_orders_words_count_check" -> "Количество слов не может быть отрицательным.";
            default -> "Проверьте введённые значения и попробуйте ещё раз.";
        };
    }

    private static String constraint(SQLException sql) {
        if (sql instanceof PSQLException postgres && postgres.getServerErrorMessage() != null) {
            String name = postgres.getServerErrorMessage().getConstraint();
            if (name != null) {
                return name;
            }
        }
        return "";
    }

    private static String orderMessage(SQLException sql, String fallback) {
        if (!(sql instanceof PSQLException postgres) || postgres.getServerErrorMessage() == null) {
            return fallback;
        }
        String message = postgres.getServerErrorMessage().getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("плановая дата окончания")) {
            return "Плановый срок не может быть раньше даты запроса. Проверьте обе даты.";
        }
        if (message.contains("фактическая дата окончания")) {
            return "Дата завершения не может быть раньше даты запроса.";
        }
        if (message.contains("совпадать")) {
            return message.startsWith("язык оригинала")
                    ? "Этот язык уже выбран для перевода. Выберите другой язык оригинала."
                    : "Язык перевода совпадает с языком оригинала. Выберите другой язык.";
        }
        if (message.contains("уже завершён")) {
            return "Заказ уже завершён. Обновите список, чтобы увидеть его состояние.";
        }
        if (message.contains("не назначен переводчик")) {
            return "Чтобы завершить заказ, сначала назначьте переводчика.";
        }
        if (message.contains("не назначен ни один целевой язык")) {
            return "Чтобы завершить заказ, сначала добавьте язык перевода.";
        }
        if (message.contains("уже назначен")) {
            return "Этот переводчик уже назначен на заказ.";
        }
        if (message.contains("уже добавлен")) {
            return "Этот язык уже добавлен к заказу.";
        }
        if (message.contains("не передан ни один переводчик")) {
            return "Выберите хотя бы одного переводчика.";
        }
        if (message.contains("не существует")) {
            return "Заказ или выбранная запись больше не доступны. Обновите список и повторите действие.";
        }
        return fallback;
    }
}
