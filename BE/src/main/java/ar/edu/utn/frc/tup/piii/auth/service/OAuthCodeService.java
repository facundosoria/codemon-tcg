package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.shared.redis.RedisKeyBuilder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

/**
 * Entrega los tokens del login social sin ponerlos en la URL: el callback lleva un código
 * de un solo uso y vida corta que el front canjea por POST.
 */
@Service
@RequiredArgsConstructor
public class OAuthCodeService {

    static final Duration CODE_TTL = Duration.ofSeconds(60);
    private static final int CODE_BYTES = 32;

    private final StringRedisTemplate redisTemplate;
    private final RedisKeyBuilder keyBuilder;
    private final AuthTokenService authTokenService;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public String createCode(AuthResponse tokens) {
        byte[] bytes = new byte[CODE_BYTES];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        try {
            redisTemplate.opsForValue().set(key(code), objectMapper.writeValueAsString(tokens), CODE_TTL);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store OAuth code", e);
        }
        return code;
    }

    public AuthResponse exchange(String code) {
        // GETDEL es atómico: dos canjes simultáneos del mismo código no pueden ganar ambos.
        String json = redisTemplate.opsForValue().getAndDelete(key(code));
        if (json == null) {
            throw new BadCredentialsException("Invalid or expired code");
        }
        try {
            return objectMapper.readValue(json, AuthResponse.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read OAuth code", e);
        }
    }

    private String key(String code) {
        return keyBuilder.build("oauth", "code", authTokenService.hashToken(code));
    }
}
