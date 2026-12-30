package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.domain.enums.Role;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {
    private static final String EMAIL = "member@example.invalid";
    private static final String UNKNOWN_EMAIL = "nobody@example.invalid";

    private UserRepository userRepository;
    private EmailService emailService;
    private BCryptPasswordEncoder passwordEncoder;
    private MutableClock clock;
    private PasswordResetService service;
    private User user;
    private final AtomicReference<String> sentCode = new AtomicReference<>();
    private Object originalSecret;

    @BeforeEach
    void setUp() {
        originalSecret = ReflectionTestUtils.getField(JwtUtil.class, "SECRET_KEY");
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", "01234567890123456789012345678901");

        userRepository = mock(UserRepository.class);
        emailService = mock(EmailService.class);
        passwordEncoder = new BCryptPasswordEncoder();
        // JwtUtil은 iat에 실제 시스템 시각을 쓰므로 테스트 시계도 실제 시각에서 시작한다
        clock = new MutableClock(Instant.now());
        service = new PasswordResetService(userRepository, emailService, passwordEncoder, Runnable::run, clock);

        user = User.builder().email(EMAIL).password(passwordEncoder.encode("old-password")).role(Role.ROLE_USER).build();
        user.setId(42L);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.findByEmail(UNKNOWN_EMAIL)).thenReturn(Optional.empty());
        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        doAnswer(invocation -> {
            sentCode.set(invocation.getArgument(1));
            return null;
        }).when(emailService).sendPasswordResetEmail(eq(EMAIL), anyString());
    }

    @AfterEach
    void restoreSecret() {
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", originalSecret);
    }

    @Test
    void resetsPasswordWithOneTimeTokenAndInvalidatesOlderTokens() {
        JwtUtil jwt = new JwtUtil(userRepository, mock(MemberTokenRevocationService.class));
        String oldAccess = jwt.generateAccessToken(42L, EMAIL, Role.ROLE_USER, UUID.randomUUID().toString());
        assertThat(jwt.isValidMemberAccessToken(oldAccess)).isTrue();

        service.sendCode(EMAIL);
        assertThat(sentCode.get()).matches("\\d{6}");

        String token = service.verifyCode(EMAIL, sentCode.get());
        // 토큰 iat(초 단위)가 변경 시각보다 확실히 앞서도록 1초 뒤에 변경한다
        clock.advance(Duration.ofSeconds(1));
        service.resetPassword(token, "new-password", "new-password");

        assertThat(passwordEncoder.matches("new-password", user.getPassword())).isTrue();
        assertThat(user.getPasswordChangedAt()).isEqualTo(clock.instant());
        assertThat(jwt.isValidMemberAccessToken(oldAccess)).isFalse();

        assertThatThrownBy(() -> service.resetPassword(token, "another-pw", "another-pw"))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PASSWORD_RESET_TOKEN_INVALID);
    }

    @Test
    void unknownEmailGetsSameSendResponseButNoMailAndNeverVerifies() {
        service.sendCode(UNKNOWN_EMAIL);
        verify(emailService, never()).sendPasswordResetEmail(any(), any());

        for (int i = 0; i < PasswordResetService.MAX_FAILED_ATTEMPTS - 1; i++) {
            assertError(() -> service.verifyCode(UNKNOWN_EMAIL, "123456"), ErrorCode.PASSWORD_RESET_CODE_INVALID);
        }
        assertError(() -> service.verifyCode(UNKNOWN_EMAIL, "123456"), ErrorCode.PASSWORD_RESET_ATTEMPTS_EXCEEDED);
    }

    @Test
    void locksAfterFiveFailuresUntilResend() {
        service.sendCode(EMAIL);
        String code = sentCode.get();
        String wrong = code.equals("111111") ? "222222" : "111111";

        for (int i = 0; i < PasswordResetService.MAX_FAILED_ATTEMPTS - 1; i++) {
            assertError(() -> service.verifyCode(EMAIL, wrong), ErrorCode.PASSWORD_RESET_CODE_INVALID);
        }
        assertError(() -> service.verifyCode(EMAIL, wrong), ErrorCode.PASSWORD_RESET_ATTEMPTS_EXCEEDED);
        // 잠긴 뒤에는 맞는 번호도 거부한다
        assertError(() -> service.verifyCode(EMAIL, code), ErrorCode.PASSWORD_RESET_ATTEMPTS_EXCEEDED);

        clock.advance(PasswordResetService.SEND_COOLDOWN);
        service.sendCode(EMAIL);
        assertThat(service.verifyCode(EMAIL, sentCode.get())).isNotBlank();
    }

    @Test
    void enforcesResendCooldownAndCodeExpiry() {
        service.sendCode(EMAIL);
        assertError(() -> service.sendCode(EMAIL), ErrorCode.PASSWORD_RESET_SEND_COOLDOWN);

        clock.advance(PasswordResetService.CODE_TTL);
        assertError(() -> service.verifyCode(EMAIL, sentCode.get()), ErrorCode.PASSWORD_RESET_CODE_EXPIRED);
    }

    @Test
    void validatesNewPasswordBeforeConsumingToken() {
        service.sendCode(EMAIL);
        String token = service.verifyCode(EMAIL, sentCode.get());

        assertError(() -> service.resetPassword(token, "12345", "12345"), ErrorCode.PASSWORD_TOO_SHORT);
        assertError(() -> service.resetPassword(token, "123456", "1234567"), ErrorCode.PASSWORD_MISMATCH);

        service.resetPassword(token, "123456", "123456");
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(passwordEncoder.matches("123456", saved.getValue().getPassword())).isTrue();
    }

    @Test
    void resetTokenExpires() {
        service.sendCode(EMAIL);
        String token = service.verifyCode(EMAIL, sentCode.get());
        clock.advance(PasswordResetService.RESET_TOKEN_TTL);
        assertError(() -> service.resetPassword(token, "new-password", "new-password"),
                ErrorCode.PASSWORD_RESET_TOKEN_INVALID);
    }

    private static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(expected);
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
