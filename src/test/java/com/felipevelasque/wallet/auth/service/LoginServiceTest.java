package com.felipevelasque.wallet.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.felipevelasque.wallet.auth.dto.LoginRequest;
import com.felipevelasque.wallet.auth.dto.TokenResponse;
import com.felipevelasque.wallet.common.exception.UnauthorizedException;
import com.felipevelasque.wallet.user.domain.Document;
import com.felipevelasque.wallet.user.domain.User;
import com.felipevelasque.wallet.user.domain.UserType;
import com.felipevelasque.wallet.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    private static final String DUMMY_HASH = "{bcrypt}dummy";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private TokenService tokenService;

    private LoginService service;

    private final User ana =
            User.register("Ana", Document.of("52998224725"), "ana@mail.com", "{bcrypt}real", UserType.CUSTOMER);

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(any())).thenReturn(DUMMY_HASH);
        service = new LoginService(userRepository, passwordEncoder, tokenService);
    }

    @Test
    void issuesTokenWhenPasswordMatches() {
        TokenResponse token = new TokenResponse("jwt", "Bearer", 3600);
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(ana));
        when(passwordEncoder.matches("secret123", "{bcrypt}real")).thenReturn(true);
        when(tokenService.issue(ana)).thenReturn(token);

        assertThat(service.login(new LoginRequest(" ANA@mail.com ", "secret123"))).isEqualTo(token);
    }

    @Test
    void rejectsWrongPassword() {
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(ana));
        when(passwordEncoder.matches("wrong", "{bcrypt}real")).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginRequest("ana@mail.com", "wrong")))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_CREDENTIALS");
        verify(tokenService, never()).issue(any());
    }

    @Test
    void unknownEmailStillSpendsTimeCheckingADummyHash() {
        when(userRepository.findByEmail("ghost@mail.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("ghost@mail.com", "secret123")))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("code").isEqualTo("INVALID_CREDENTIALS");

        // Same slow BCrypt work as a real user, so response time does not reveal the e-mail is unknown.
        verify(passwordEncoder).matches("secret123", DUMMY_HASH);
    }
}
