package ar.edu.utn.frc.tup.piii.auth.service;

import ar.edu.utn.frc.tup.piii.auth.dto.AuthResponse;
import ar.edu.utn.frc.tup.piii.shared.redis.RedisKeyBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OAuthCodeServiceTest {

    private final Map<String, String> store = new HashMap<>();
    private ValueOperations<String, String> values;
    private OAuthCodeService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(i -> store.put(i.getArgument(0), i.getArgument(1)))
                .when(values).set(anyString(), anyString(), eq(OAuthCodeService.CODE_TTL));
        when(values.getAndDelete(anyString())).thenAnswer(i -> store.remove(i.<String>getArgument(0)));

        RedisKeyBuilder keys = mock(RedisKeyBuilder.class);
        when(keys.build(eq("oauth"), eq("code"), anyString())).thenAnswer(i -> "test:oauth:code:" + i.getArgument(2));
        AuthTokenService tokens = mock(AuthTokenService.class);
        when(tokens.hashToken(anyString())).thenAnswer(i -> "hash-" + i.getArgument(0).hashCode());

        service = new OAuthCodeService(redis, keys, tokens, new ObjectMapper());
    }

    @Test
    void code_can_be_exchanged_only_once() {
        AuthResponse issued = new AuthResponse("access", "refresh", 900L);

        String code = service.createCode(issued);

        verify(values).set(anyString(), anyString(), eq(OAuthCodeService.CODE_TTL));
        assertThat(store.keySet()).noneMatch(k -> k.contains(code));
        assertThat(service.exchange(code)).isEqualTo(issued);
        assertThatThrownBy(() -> service.exchange(code)).isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void unknown_code_is_rejected() {
        assertThatThrownBy(() -> service.exchange("nope")).isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void each_code_is_different() {
        AuthResponse issued = new AuthResponse("access", "refresh", 900L);

        assertThat(service.createCode(issued)).isNotEqualTo(service.createCode(issued));
    }
}
