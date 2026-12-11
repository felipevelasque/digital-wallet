package com.felipevelasque.wallet.support;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Generates random, valid CPFs and CNPJs for tests.
 *
 * <p>Integration tests share one database and the ledger cannot be cleaned (it is append-only),
 * so every test creates its own unique users instead of relying on cleanup.
 */
public final class TestDocuments {

    private TestDocuments() {
    }

    public static String randomCpf() {
        int[] digits = new int[11];
        for (int i = 0; i < 9; i++) {
            digits[i] = ThreadLocalRandom.current().nextInt(10);
        }
        digits[9] = checkDigit(digits, 9, 10);
        digits[10] = checkDigit(digits, 10, 11);
        return join(digits);
    }

    public static String randomCnpj() {
        int[] digits = new int[14];
        for (int i = 0; i < 12; i++) {
            digits[i] = ThreadLocalRandom.current().nextInt(10);
        }
        digits[12] = cnpjCheckDigit(digits, new int[] {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        digits[13] = cnpjCheckDigit(digits, new int[] {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2});
        return join(digits);
    }

    private static int checkDigit(int[] digits, int length, int firstWeight) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += digits[i] * (firstWeight - i);
        }
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }

    private static int cnpjCheckDigit(int[] digits, int[] weights) {
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += digits[i] * weights[i];
        }
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }

    private static String join(int[] digits) {
        StringBuilder sb = new StringBuilder();
        for (int digit : digits) {
            sb.append(digit);
        }
        return sb.toString();
    }
}
