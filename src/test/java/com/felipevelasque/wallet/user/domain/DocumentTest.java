package com.felipevelasque.wallet.user.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Pure unit tests: no Spring, no database, they run in milliseconds. */
class DocumentTest {

    @Test
    void acceptsValidCpfAndRemovesFormatting() {
        Document document = Document.of("529.982.247-25");

        assertThat(document.value()).isEqualTo("52998224725");
        assertThat(document.isCpf()).isTrue();
        assertThat(document.isCnpj()).isFalse();
    }

    @Test
    void acceptsValidNumericCnpj() {
        Document document = Document.of("11.222.333/0001-81");

        assertThat(document.value()).isEqualTo("11222333000181");
        assertThat(document.isCnpj()).isTrue();
    }

    @Test
    void acceptsValidAlphanumericCnpj() {
        // Example published by the Receita Federal for the new CNPJ format (July 2026).
        Document document = Document.of("12.abc.345/01de-35");

        assertThat(document.value()).isEqualTo("12ABC34501DE35");
        assertThat(document.isCnpj()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "529.982.247-24",     // wrong check digit
        "111.111.111-11",     // all digits equal: passes the math, but is not a real CPF
        "12345",              // wrong length
        "11.222.333/0001-80", // CNPJ with wrong check digit
        "12.ABC.345/01DE-3A", // CNPJ check digits must be numeric
        "abc.def.ghi-jk",
        ""
    })
    void rejectsInvalidDocuments(String raw) {
        assertThatThrownBy(() -> Document.of(raw))
                .isInstanceOf(InvalidDocumentException.class)
                .hasMessage("Invalid CPF or CNPJ.");
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> Document.of(null)).isInstanceOf(InvalidDocumentException.class);
    }

    @Test
    void neverPrintsAFullCpf() {
        assertThat(Document.of("52998224725")).hasToString("***.982.247-**");
    }

    @Test
    void printsCnpjFormatted() {
        assertThat(Document.of("11222333000181")).hasToString("11.222.333/0001-81");
    }

    @Test
    void documentsWithSameValueAreEqual() {
        assertThat(Document.of("529.982.247-25")).isEqualTo(Document.of("52998224725"));
    }
}
