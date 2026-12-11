package com.felipevelasque.wallet.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.felipevelasque.wallet.account.domain.Account;
import com.felipevelasque.wallet.account.repository.AccountRepository;
import com.felipevelasque.wallet.auth.dto.RegisterRequest;
import com.felipevelasque.wallet.auth.dto.RegisterResponse;
import com.felipevelasque.wallet.common.exception.ConflictException;
import com.felipevelasque.wallet.user.domain.User;
import com.felipevelasque.wallet.user.domain.UserType;
import com.felipevelasque.wallet.user.repository.UserRepository;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit test with Mockito: the repositories and the encoder are fakes, so we test only the
 * service's own logic (order of steps, error translation), without a database.
 */
@ExtendWith(MockitoExtension.class)
class RegistrationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private RegistrationService service;

    private final RegisterRequest request =
            new RegisterRequest("Ana Souza", "529.982.247-25", "Ana@Mail.com", "secret123", UserType.CUSTOMER);

    @Test
    void hashesPasswordAndOpensAccount() {
        when(passwordEncoder.encode("secret123")).thenReturn("{bcrypt}hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> withId(call.getArgument(0)));
        when(accountRepository.save(any(Account.class))).thenAnswer(call -> withId(call.getArgument(0)));

        RegisterResponse response = service.register(request);

        ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(savedUser.capture());
        assertThat(savedUser.getValue().getPasswordHash()).isEqualTo("{bcrypt}hashed");
        assertThat(savedUser.getValue().getEmail()).isEqualTo("ana@mail.com");

        ArgumentCaptor<Account> savedAccount = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(savedAccount.capture());
        assertThat(savedAccount.getValue().getUserId()).isEqualTo(response.userId());
        assertThat(response.accountId()).isNotNull();
    }

    @Test
    void rejectsEmailAlreadyRegistered() {
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("EMAIL_ALREADY_REGISTERED");

        verify(userRepository, never()).saveAndFlush(any());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void rejectsDocumentAlreadyRegistered() {
        when(userRepository.existsByDocument(any())).thenReturn(true);

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("DOCUMENT_ALREADY_REGISTERED");
    }

    @Test
    void translatesUniqueViolationFromConcurrentRequest() {
        // Simulates the race: the existence check passed, but another request inserted
        // the same e-mail first, so the database UNIQUE constraint fired.
        var cause = new ConstraintViolationException("duplicate", new SQLException(), "uk_users_email");
        when(passwordEncoder.encode(any())).thenReturn("{bcrypt}hashed");
        when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate", cause));

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("EMAIL_ALREADY_REGISTERED");

        verify(accountRepository, never()).save(any());
    }

    /** In production the database generates the id; in a unit test we set it ourselves. */
    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
