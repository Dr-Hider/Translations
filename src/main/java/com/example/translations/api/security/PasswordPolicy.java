package com.example.translations.api.security;

public final class PasswordPolicy {
    public static final String RULES = "Пароль должен содержать 12–64 символа ASCII без пробелов, "
            + "заглавную и строчную буквы, цифру и специальный символ.";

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
            throw new IllegalArgumentException(RULES);
        }
    }
}
