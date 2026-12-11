package com.felipevelasque.wallet.auth.service;

import com.felipevelasque.wallet.auth.dto.LoginRequest;
import com.felipevelasque.wallet.auth.dto.TokenResponse;
import com.felipevelasque.wallet.common.exception.UnauthorizedException;
import com.felipevelasque.wallet.user.domain.User;
import com.felipevelasque.wallet.user.repository.UserRepository;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks e-mail and password and issues a token.
 *
 * <p>Protection against user enumeration: an attacker must not be able to discover
 * which e-mails are registered. So "unknown e-mail" and "wrong password" return the
 * <em>same</em> error, and take about the <em>same time</em>: when the user does not exist,
 * we still run a BCrypt comparison against a dummy hash. Otherwise the fast "not found"
 * response would give the answer away.
 */
@Service
public class LoginService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final String dummyHash;

    public LoginService(UserRepository userRepository, PasswordEncoder passwordEncoder, TokenService tokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        Optional<User> user = userRepository.findByEmail(User.normalizeEmail(request.email()));

        String hashToCheck = user.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);

        if (user.isEmpty() || !passwordMatches) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid e-mail or password.");
        }
        return tokenService.issue(user.get());
    }
}
