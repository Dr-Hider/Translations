package com.example.translations.api.security;

import com.example.translations.api.exception.UserMessageException;

public final class PasswordPolicy {
    public static final String RULES = "Пароль должен содержать от 12 до 64 знаков без пробелов, "
            + "заглавную и строчную латинские буквы, цифру и знак, например ! или ?.";

    private PasswordPolicy() {
    }

    public static void validate(char[] password) {
        boolean lower = false;
        boolean upper = false;
        boolean digit = false;
        boolean special = false;
        boolean printable = true;

        for (char character : password) {
            lower |= character >= 'a' && character <= 'z';
            upper |= character >= 'A' && character <= 'Z';
            digit |= character >= '0' && character <= '9';
            special |= character >= '!' && character <= '~' && !Character.isLetterOrDigit(character);
            printable &= character >= '!' && character <= '~';
        }

        if (password.length < 12 || password.length > 64 || !printable || !lower || !upper || !digit || !special) {
            throw new UserMessageException(RULES);
        }
    }
}
