package com.felipevelasque.wallet.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * A wallet user. Created only through {@link #register}, which enforces the rules:
 * a CUSTOMER is identified by a CPF and a MERCHANT by a CNPJ.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 14, unique = true)
    private Document document;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserType type;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Required by JPA. Not for application code. */
    protected User() {
    }

    private User(String name, Document document, String email, String passwordHash, UserType type) {
        this.name = name.strip();
        this.document = document;
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.type = type;
        this.createdAt = Instant.now();
    }

    /**
     * @param passwordHash the already-hashed password; the domain never sees a plain password
     */
    public static User register(String name, Document document, String email, String passwordHash, UserType type) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(passwordHash, "passwordHash");
        Objects.requireNonNull(type, "type");

        if (type == UserType.CUSTOMER && !document.isCpf()) {
            throw new InvalidDocumentException("A customer must be registered with a CPF.");
        }
        if (type == UserType.MERCHANT && !document.isCnpj()) {
            throw new InvalidDocumentException("A merchant must be registered with a CNPJ.");
        }
        return new User(name, document, email, passwordHash, type);
    }

    /** E-mails are case-insensitive in practice: "Ana@Mail.com" and "ana@mail.com" are the same user. */
    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Document getDocument() {
        return document;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserType getType() {
        return type;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
