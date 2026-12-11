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
 * Against user enumeration, "unknown e-mail" and "wrong password" return the same error and take
 * about the same time: an unknown e-mail is still checked against a dummy BCrypt hash, or the
 * faster answer would reveal it.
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
