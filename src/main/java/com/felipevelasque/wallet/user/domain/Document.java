package com.felipevelasque.wallet.user.domain;

import java.util.Objects;

/**
 * A Brazilian tax id: CPF (people) or CNPJ (businesses).
 *
 * <p>A value object: immutable, compared by value, and impossible to create in an invalid
 * state. If you hold a {@code Document}, its check digits are correct.
 *
 * <p>Supports the alphanumeric CNPJ introduced by the Receita Federal in July 2026
 * (letters in the first 12 positions, numeric check digits). Numeric CNPJs are a special
 * case of the same algorithm.
 *
 * @param value digits only (CPF) or uppercase letters and digits (CNPJ), no punctuation
 */
public record Document(String value) {

    private static final int CPF_LENGTH = 11;
    private static final int CNPJ_LENGTH = 14;
    private static final int[] CNPJ_FIRST_WEIGHTS = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] CNPJ_SECOND_WEIGHTS = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    public Document {
        Objects.requireNonNull(value, "document value must not be null");
        if (!isValidCpf(value) && !isValidCnpj(value)) {
            throw new InvalidDocumentException("Invalid CPF or CNPJ.");
        }
    }

    /** Accepts formatted input ("529.982.247-25", "12.ABC.345/01DE-35") and normalizes it. */
    public static Document of(String raw) {
        if (raw == null) {
            throw new InvalidDocumentException("Invalid CPF or CNPJ.");
        }
        String normalized = raw.replaceAll("[.\\-/\\s]", "").toUpperCase();
        return new Document(normalized);
    }

    public boolean isCpf() {
        return value.length() == CPF_LENGTH;
    }

    public boolean isCnpj() {
        return value.length() == CNPJ_LENGTH;
    }

    /**
     * Never print a full CPF: it is personal data (LGPD) and logs end up in many places.
     * A CNPJ identifies a company and is public, so it is shown formatted.
     */
    @Override
    public String toString() {
        if (isCpf()) {
            return "***." + value.substring(3, 6) + "." + value.substring(6, 9) + "-**";
        }
        return value.substring(0, 2) + "." + value.substring(2, 5) + "." + value.substring(5, 8)
                + "/" + value.substring(8, 12) + "-" + value.substring(12);
    }

    // ----- check digit algorithms (modulo 11) -----

    private static boolean isValidCpf(String value) {
        if (!value.matches("\\d{11}") || allSameCharacter(value)) {
            return false;
        }
        int firstDigit = cpfCheckDigit(value, 9);
        int secondDigit = cpfCheckDigit(value, 10);
        return firstDigit == digitAt(value, 9) && secondDigit == digitAt(value, 10);
    }

    /** Weights go from (length + 1) down to 2 over the first {@code length} digits. */
    private static int cpfCheckDigit(String value, int length) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += digitAt(value, i) * (length + 1 - i);
        }
        return checkDigitFromSum(sum);
    }

    private static boolean isValidCnpj(String value) {
        if (!value.matches("[0-9A-Z]{12}\\d{2}") || allSameCharacter(value)) {
            return false;
        }
        int firstDigit = cnpjCheckDigit(value, CNPJ_FIRST_WEIGHTS);
        int secondDigit = cnpjCheckDigit(value, CNPJ_SECOND_WEIGHTS);
        return firstDigit == digitAt(value, 12) && secondDigit == digitAt(value, 13);
    }

    /** Each character is worth its ASCII code minus 48: '0'..'9' = 0..9, 'A' = 17, 'B' = 18... */
    private static int cnpjCheckDigit(String value, int[] weights) {
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += (value.charAt(i) - '0') * weights[i];
        }
        return checkDigitFromSum(sum);
    }

    private static int checkDigitFromSum(int sum) {
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }

    private static int digitAt(String value, int index) {
        return value.charAt(index) - '0';
    }

    private static boolean allSameCharacter(String value) {
        return value.chars().allMatch(c -> c == value.charAt(0));
    }
}
