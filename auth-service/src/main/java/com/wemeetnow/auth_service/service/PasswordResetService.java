package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.UserRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 비밀번호 찾기(AU-05): 이메일 인증번호로 본인 확인 후 새 비밀번호를 설정한다.
 *
 * <ul>
 *   <li>가입하지 않은 이메일도 발송 요청은 똑같이 성공 응답하고, 인증번호 검증도 똑같이 실패한다 (가입 여부 노출 방지)</li>
 *   <li>같은 이메일로는 60초에 한 번만 발송한다. 인증번호는 5분간 유효하고, 5회 틀리면 재발송 전까지 검증을 막는다</li>
 *   <li>인증에 성공하면 10분짜리 1회용 재설정 토큰을 발급하고, 새 비밀번호 저장에는 그 토큰만 받는다</li>
 *   <li>비밀번호를 바꾸면 passwordChangedAt을 기록해 그 전에 발급된 모든 회원 토큰을 거부한다 (JwtUtil)</li>
 * </ul>
 *
 * 회원가입 이메일 인증(EmailServiceImpl)과 같이 메모리에 보관하므로 auth-service 인스턴스가 하나일 때를 전제로 한다.
 */
@Service
@Slf4j
public class PasswordResetService {
    static final Duration CODE_TTL = Duration.ofMinutes(5);
    static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);
    static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(10);
    /** 만료 후에도 "만료됐어요" 안내를 줄 수 있도록 잠시 더 보관한 뒤 정리한다 */
    private static final Duration CHALLENGE_RETENTION = CODE_TTL.plusMinutes(30);
    static final int MAX_FAILED_ATTEMPTS = 5;
    static final int MIN_PASSWORD_LENGTH = 6;
    /** 무작위 이메일로 발송을 반복해 메모리를 채우는 것을 막는 상한 */
    static final int MAX_PENDING = 10_000;
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final EmailService emailService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final Executor mailExecutor;
    private final ExecutorService ownedExecutor;
    private final Clock clock;

    private final Map<String, Challenge> challenges = new ConcurrentHashMap<>();
    /** key: 재설정 토큰의 SHA-256. 토큰 원문은 저장하지 않는다 */
    private final Map<String, ResetGrant> resetGrants = new ConcurrentHashMap<>();

    @Autowired
    public PasswordResetService(UserRepository userRepository,
                                EmailService emailService,
                                BCryptPasswordEncoder passwordEncoder) {
        this(userRepository, emailService, passwordEncoder,
                Executors.newFixedThreadPool(2, runnable -> {
                    Thread thread = new Thread(runnable, "password-reset-mail");
                    thread.setDaemon(true);
                    return thread;
                }),
                Clock.systemUTC());
    }

    PasswordResetService(UserRepository userRepository,
                         EmailService emailService,
                         BCryptPasswordEncoder passwordEncoder,
                         Executor mailExecutor,
                         Clock clock) {
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
        this.mailExecutor = mailExecutor;
        this.ownedExecutor = mailExecutor instanceof ExecutorService service ? service : null;
        this.clock = clock;
    }

    @PreDestroy
    void shutdown() {
        if (ownedExecutor != null) ownedExecutor.shutdown();
    }

    /**
     * 인증번호를 발급하고, 가입된(비밀번호가 있는) 계정이면 메일을 보낸다.
     * 메일은 비동기로 보내 가입 여부에 따라 응답 시간이 달라지지 않게 한다.
     */
    @Transactional(readOnly = true)
    public void sendCode(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        Instant now = clock.instant();
        purgeExpired(now);

        // 소셜 로그인 계정처럼 비밀번호가 없는 계정은 재설정 대상이 아니다
        Long userId = userRepository.findByEmail(email)
                .filter(user -> user.getPassword() != null && !user.getPassword().isBlank())
                .map(User::getId)
                .orElse(null);
        String code = generateCode();

        challenges.compute(email, (key, previous) -> {
            if (previous != null && now.isBefore(previous.sentAt.plus(SEND_COOLDOWN))) {
                throw new CustomException(ErrorCode.PASSWORD_RESET_SEND_COOLDOWN);
            }
            if (previous == null && challenges.size() >= MAX_PENDING) {
                throw new CustomException(ErrorCode.PASSWORD_RESET_BUSY);
            }
            return new Challenge(userId, code, now);
        });

        if (userId == null) return;
        mailExecutor.execute(() -> {
            try {
                emailService.sendPasswordResetEmail(email, code);
            } catch (Exception e) {
                // 이메일 주소·인증번호는 로그에 남기지 않는다
                log.error("비밀번호 재설정 메일 발송 실패: userId={}", userId, e);
            }
        });
    }

    /** 인증번호가 맞으면 1회용 재설정 토큰을 돌려준다 */
    public String verifyCode(String rawEmail, String rawCode) {
        String email = normalizeEmail(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();
        Instant now = clock.instant();

        Challenge challenge = challenges.get(email);
        if (challenge == null) throw new CustomException(ErrorCode.PASSWORD_RESET_CODE_INVALID);

        // 같은 인증번호에 동시에 여러 번 대입해 시도 횟수 제한을 넘기지 못하도록 챌린지 단위로 직렬화한다
        synchronized (challenge) {
            if (challenge.used) throw new CustomException(ErrorCode.PASSWORD_RESET_CODE_INVALID);
            if (!now.isBefore(challenge.sentAt.plus(CODE_TTL))) {
                throw new CustomException(ErrorCode.PASSWORD_RESET_CODE_EXPIRED);
            }
            if (challenge.failedAttempts >= MAX_FAILED_ATTEMPTS) {
                throw new CustomException(ErrorCode.PASSWORD_RESET_ATTEMPTS_EXCEEDED);
            }

            boolean matches = challenge.userId != null && MessageDigest.isEqual(
                    challenge.code.getBytes(StandardCharsets.UTF_8),
                    code.getBytes(StandardCharsets.UTF_8));
            if (!matches) {
                challenge.failedAttempts++;
                throw new CustomException(challenge.failedAttempts >= MAX_FAILED_ATTEMPTS
                        ? ErrorCode.PASSWORD_RESET_ATTEMPTS_EXCEEDED
                        : ErrorCode.PASSWORD_RESET_CODE_INVALID);
            }

            challenge.used = true;
            challenges.remove(email, challenge);
        }

        String token = generateResetToken();
        resetGrants.put(sha256(token), new ResetGrant(challenge.userId, now.plus(RESET_TOKEN_TTL)));
        return token;
    }

    /** 재설정 토큰을 소모하고 새 비밀번호를 저장한다. 기존에 로그인된 기기는 모두 로그아웃된다 */
    @Transactional
    public void resetPassword(String resetToken, String newPassword, String newPasswordConfirm) {
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new CustomException(ErrorCode.PASSWORD_TOO_SHORT);
        }
        if (!newPassword.equals(newPasswordConfirm)) {
            throw new CustomException(ErrorCode.PASSWORD_MISMATCH);
        }
        if (resetToken == null || resetToken.isBlank()) {
            throw new CustomException(ErrorCode.PASSWORD_RESET_TOKEN_INVALID);
        }

        Instant now = clock.instant();
        // 입력값 검증을 통과한 뒤에만 토큰을 소모한다 (비밀번호 형식 오류로 처음부터 다시 하지 않도록)
        ResetGrant grant = resetGrants.remove(sha256(resetToken));
        if (grant == null || !now.isBefore(grant.expiresAt)) {
            throw new CustomException(ErrorCode.PASSWORD_RESET_TOKEN_INVALID);
        }

        User user = userRepository.findById(grant.userId)
                .orElseThrow(() -> new CustomException(ErrorCode.PASSWORD_RESET_TOKEN_INVALID));
        user.resetPassword(passwordEncoder.encode(newPassword), now);
        userRepository.save(user);
    }

    private void purgeExpired(Instant now) {
        challenges.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().sentAt.plus(CHALLENGE_RETENTION)));
        resetGrants.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt));
    }

    private String normalizeEmail(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.trim();
        if (email.isEmpty() || email.length() > MAX_EMAIL_LENGTH || !email.contains("@")) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        return email;
    }

    private static String generateCode() {
        return String.valueOf(100_000 + SECURE_RANDOM.nextInt(900_000));
    }

    private static String generateResetToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }

    /** userId가 null이면 가입하지 않은 이메일: 메일은 보내지 않고, 검증은 항상 실패한다 */
    private static final class Challenge {
        private final Long userId;
        private final String code;
        private final Instant sentAt;
        private int failedAttempts;
        private boolean used;

        private Challenge(Long userId, String code, Instant sentAt) {
            this.userId = userId;
            this.code = code;
            this.sentAt = sentAt;
        }
    }

    private record ResetGrant(Long userId, Instant expiresAt) {
    }
}
