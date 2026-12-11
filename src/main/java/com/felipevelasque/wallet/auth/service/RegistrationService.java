package com.felipevelasque.wallet.auth.service;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.auth.dto.RegisterRequest;
import com.felipevelasque.wallet.auth.dto.RegisterResponse;
import com.felipevelasque.wallet.common.exception.ConflictException;
import com.felipevelasque.wallet.user.domain.Document;
import com.felipevelasque.wallet.user.domain.User;
import com.felipevelasque.wallet.user.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers a user and opens their account, atomically: there is never a user without
 * an account, or an account without a user.
 */
@Service
public class RegistrationService {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    // Constructor injection: dependencies are explicit, final, and easy to pass in unit tests.
    public RegistrationService(
            UserRepository userRepository, AccountRepository accountRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        Document document = Document.of(request.document());
        String email = User.normalizeEmail(request.email());

        // Fast, friendly check for the common case...
        if (userRepository.existsByEmail(email)) {
            throw emailAlreadyRegistered();
        }
        if (userRepository.existsByDocument(document)) {
            throw documentAlreadyRegistered();
        }

        User user = User.register(
                request.name(), document, email, passwordEncoder.encode(request.password()), request.type());
        user = saveUser(user);
        Account account = accountRepository.save(Account.openFor(user.getId()));

        return new RegisterResponse(
                user.getId(), account.getId(), user.getName(), user.getEmail(), user.getType(), user.getCreatedAt());
    }

    /**
     * ...but two identical requests can pass the check above at the same time ("check-then-act"
     * race). The UNIQUE constraints in the database are the real guarantee; here we translate
     * their violation into the same 409 response.
     */
    private User saveUser(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            String constraint = ex.getCause() instanceof ConstraintViolationException cve ? cve.getConstraintName() : null;
            if ("uk_users_email".equals(constraint)) {
                throw emailAlreadyRegistered();
            }
            if ("uk_users_document".equals(constraint)) {
                throw documentAlreadyRegistered();
            }
            throw ex;
        }
    }

    private static ConflictException emailAlreadyRegistered() {
        return new ConflictException("EMAIL_ALREADY_REGISTERED", "This e-mail is already registered.");
    }

    private static ConflictException documentAlreadyRegistered() {
        return new ConflictException("DOCUMENT_ALREADY_REGISTERED", "This CPF/CNPJ is already registered.");
    }
}
