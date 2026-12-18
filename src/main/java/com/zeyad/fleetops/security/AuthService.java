package com.zeyad.fleetops.security;

import java.time.Duration;
import java.time.Instant;

import com.zeyad.fleetops.common.ConflictException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Duration tokenTtl;

    public AuthService(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JwtProperties jwtProperties) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenTtl = jwtProperties.ttl();
    }

    @Transactional
    public AuthDtos.TokenResponse register(AuthDtos.RegisterRequest request) {
        String username = request.username().trim();
        if (userRepository.existsByUsername(username)) {
            throw new ConflictException("Username already taken: " + username);
        }
        AppUser user = new AppUser(
                username,
                passwordEncoder.encode(request.password()),
                UserRole.OPERATOR,
                Instant.now());
        userRepository.save(user);
        return issueToken(user);
    }

    @Transactional(readOnly = true)
    public AuthDtos.TokenResponse login(AuthDtos.LoginRequest request) {
        AppUser user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid username or password");
        }
        return issueToken(user);
    }

    private AuthDtos.TokenResponse issueToken(AppUser user) {
        JwtService.IssuedToken token = jwtService.issue(user);
        return new AuthDtos.TokenResponse(
                token.value(),
                "Bearer",
                tokenTtl.toSeconds(),
                user.getUsername(),
                user.getRole().name());
    }
}
