package com.felipevelasque.wallet.user.repository;

import com.felipevelasque.wallet.user.domain.Document;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Tells JPA how to store a {@link Document}: as its plain string value.
 * {@code autoApply} uses it for every {@code Document} field automatically.
 */
@Converter(autoApply = true)
public class DocumentConverter implements AttributeConverter<Document, String> {

    @Override
    public String convertToDatabaseColumn(Document document) {
        return document == null ? null : document.value();
    }

    @Override
    public Document convertToEntityAttribute(String value) {
        return value == null ? null : new Document(value);
    }
}
