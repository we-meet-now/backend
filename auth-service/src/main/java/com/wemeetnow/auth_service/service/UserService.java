package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.GuestSession;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.*;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.GuestSessionRepository;
import com.wemeetnow.auth_service.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContextException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static com.wemeetnow.auth_service.config.jwt.JwtExpirationEnums.GUEST_ACCESS_TOKEN_EXPIRATION_TIME;
import static com.wemeetnow.auth_service.config.jwt.JwtExpirationEnums.GUEST_REFRESH_TOKEN_ABSOLUTE_EXPIRATION_TIME;
import static com.wemeetnow.auth_service.config.jwt.JwtExpirationEnums.GUEST_REFRESH_TOKEN_IDLE_EXPIRATION_TIME;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class UserService{
    private final BCryptPasswordEncoder passwordEncoder;
    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;
    private final GuestSessionRepository guestSessionRepository;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Transactional
    public UserJoinResponseDto join(UserJoinRequestDto joinRequestDto) {
        log.info("회원가입 로직 진행");
        String email = joinRequestDto.getEmail();
        String password = joinRequestDto.getPassword();
        String passwordCorrect = joinRequestDto.getPasswordCorrect();

        userRepository.findByEmail(email).ifPresent((user) -> {
            throw new ApplicationContextException("이미 가입된 이메일입니다.");
        });

        if(!password.equals(passwordCorrect)){
            throw new com.wemeetnow.auth_service.exception.InvalidPasswordException("비밀번호가 일치하지 않습니다.");
        }
        User user = joinRequestDto.toEntity(passwordEncoder.encode(password), "LOCAL");
        User savedUser = userRepository.save(user);
        UserJoinResponseDto responseDto = UserJoinResponseDto.fromEntity(savedUser);
        return responseDto;
    }
    // 1. 리턴 타입을 깔끔하게 DTO 객체로 변경
    public UserLoginResponseDto login(UserLoginRequestDto loginRequestDto){
        User findUser = userRepository.findByEmail(loginRequestDto.getEmail())
                .orElseThrow(() -> new IllegalArgumentException("이메일에 존재하는 계정이 없습니다."));

        if(!passwordEncoder.matches(loginRequestDto.getPassword(), findUser.getPassword())) {
            // 2. 실패 시 ResponseEntity 대신 예외를 throw
            throw new IllegalArgumentException("비밀번호가 일치하지 않습니다.");
        }

        String sessionId = UUID.randomUUID().toString();
        String accessToken = jwtUtil.generateAccessToken(findUser.getId(), findUser.getEmail(), findUser.getRole(), sessionId);
        String refreshToken = jwtUtil.generateRefreshToken(findUser.getId(), findUser.getEmail(), findUser.getRole(), sessionId);

        return new UserLoginResponseDto(accessToken, refreshToken);
    }

    public User getUserByEmail(String email){
        return userRepository.findByEmail(email).orElseThrow(() -> new UsernameNotFoundException("일치하는 사용자 이메일이 없습니다."));
    }
    public Optional<Long> getUserIdByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByEmail(email).map(User::getId);
    }
    public Optional<User> getUserById(Long id) {
        return userRepository.findById(id);
    }
    public List<User> getAllUsers() {
        return userRepository.findAll();
    }
    /**
     * 헤더에 토큰이 유효하지 않을 경우 return 0L
     * 유효할 경우 return 사용자id:Long
     * */
    public Long getUserIdFromTokenInRequest(HttpServletRequest request) {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        Long retValue = 0L;
        try {
            String token = authorizationHeader.replace("Bearer ", "");
            if (!JwtUtil.isExpired(token)){
                retValue = JwtUtil.getId(token);
            }
        } catch (Exception e) {
            log.error("error: {}", e.getMessage());
        }
        return retValue;
    }
    public User getUserFromTokenInRequest(HttpServletRequest request) throws Exception {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        String token = authorizationHeader.replace("Bearer ", "");
        if (JwtUtil.isExpired(token)) {
            log.error("토큰이 유효하지 않습니다.");
            throw new Exception("토큰이 유효하지 않습니다.");
        }
        Optional<User> findUser = userRepository.findById(JwtUtil.getId(token));
        if (findUser.isPresent()) {
            return findUser.get();
        } else {
            log.error("사용자가 존재하지 않습니다.");
            throw new Exception("사용자가 존재하지 않습니다.");
        }
    }
    private static final String[] ADJECTIVES = {
            "행복한", "용감한", "귀여운", "똑똑한", "신나는", "멋진", "재미있는", "날쌘", "빛나는", "조용한",
            "엉뚱한", "느긋한", "상냥한", "화려한", "차분한", "달콤한", "상쾌한", "슬기로운", "신비로운", "활기찬",
            "새침한", "당당한", "포근한", "수줍은", "유쾌한", "도도한", "다정한", "식식한", "말랑한", "푹신한",
            "매력적인", "반짝이는", "영리한", "털털한", "친절한", "엄청난", "위대한", "가벼운", "재빠른", "듬직한",
            "어설픈", "바쁜", "피곤한", "배부른", "출출한", "신중한", "통통튀는", "엉뚱발랄한", "소심한", "열정적인"
    };

    private static final String[] NOUNS = {
            "호랑이", "토끼", "사자", "여우", "곰", "다람쥐", "고양이", "강아지", "펭귄", "햄스터",
            "수달", "판다", "고래", "코알라", "부엉이", "독수리", "돌고래", "알파카", "사막여우", "하프물범",
            "치타", "늑대", "표범", "사슴", "고슴도치", "기린", "하마", "얼룩말", "쿼카", "족제비",
            "오리", "거북이", "카멜레온", "미어캣", "나무늘보", "카피바라", "드래곤", "유니콘", "불사조", "페가수스",
            "마카롱", "푸딩", "붕어빵", "모찌", "컵케이크", "단팥빵", "슈크림", "젤리", "마시멜로", "도넛"
    };
    private final Random random = new Random();

    public String createRandomUsername() {
        String adjective = ADJECTIVES[random.nextInt(ADJECTIVES.length)];
        String noun = NOUNS[random.nextInt(NOUNS.length)];
        int number = 100 + random.nextInt(900);
        return adjective + noun + number;
    }

    public boolean verifyPassword(Long userId, String inputPassword) {
        Optional<User> userOptional = userRepository.findById(userId);
        if (userOptional.isEmpty()) {
            return false;
        }
        User user = userOptional.get();
        return passwordEncoder.matches(inputPassword, user.getPassword());
    }

    public boolean checkEmailDuplicate(String email) {
        return userRepository.findByEmail(email).isPresent();
    }

    @Transactional
    public UpdateUserInfoResponseDto updateUserInfo(Long userId, UpdateUserInfoRequestDto updateDto) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UsernameNotFoundException("사용자를 찾을 수 없습니다."));

        if (updateDto.getNickname() != null && !updateDto.getNickname().isEmpty()) {
            user.setNickname(updateDto.getNickname());
        }
        if (updateDto.getPhoneNumber() != null && !updateDto.getPhoneNumber().isEmpty()) {
            user.setPhoneNumber(updateDto.getPhoneNumber());
        }
        if (updateDto.getPassword() != null && !updateDto.getPassword().isEmpty()) {
            user.setPassword(passwordEncoder.encode(updateDto.getPassword()));
        }
        if (updateDto.getImgUrl() != null && !updateDto.getImgUrl().isEmpty()) {
            user.setImgUrl(updateDto.getImgUrl());
        }

        User updatedUser = userRepository.save(user);
        return UpdateUserInfoResponseDto.fromEntity(updatedUser);
    }

    @Transactional
    public UpdateUserAddressResponseDto updateUserAddress(Long userId, UpdateUserAddressRequestDto addressDto) {
        log.info("주소 정보 업데이트 시작: userId={}", userId);
        
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UsernameNotFoundException("사용자를 찾을 수 없습니다."));
        
        if (addressDto.getPostCd1() != null && !addressDto.getPostCd1().isEmpty()) {
            user.setPostCd1(addressDto.getPostCd1());
        }
        if (addressDto.getAddr1() != null && !addressDto.getAddr1().isEmpty()) {
            user.setAddr1(addressDto.getAddr1());
        }
        if (addressDto.getDetailAddr1() != null && !addressDto.getDetailAddr1().isEmpty()) {
            user.setDetailAddr1(addressDto.getDetailAddr1());
        }

        User updatedUser = userRepository.save(user);
        log.info("주소 정보 업데이트 완료: userId={}", userId);
        return UpdateUserAddressResponseDto.fromEntity(updatedUser, "주소 정보 업데이트 성공");
    }

    @Transactional
    public Long saveGuestUser(String uuid) {
        User guestUser = new User(uuid);
        User savedUser = userRepository.save(guestUser);
        return savedUser.getId();
    }

    @Transactional
    public ChatGuestTokenInfoDto issueGuestToken() {
        String uuid = UUID.randomUUID().toString();

        Long guestUserId = saveGuestUser(uuid);
        if (guestUserId == null) {
            log.error("게스트 토큰 생성 중 사용자 저장 실패: uuid={}", uuid);
            throw new CustomException(ErrorCode.GUEST_USER_CREATE_FAILED); // 5051 에러 대응
        }

        String guestToken = jwtUtil.generateGuestToken(uuid);
        if (guestToken == null) {
            log.error("게스트 토큰 생성 실패: uuid={}", uuid);
            throw new CustomException(ErrorCode.GUEST_TOKEN_CREATE_FAILED); // 5050 에러 대응
        }

        return ChatGuestTokenInfoDto.builder()
                .uuId(uuid)
                .guestToken(guestToken)
                .build();
    }

    @Transactional
    public GuestSessionResponseDto createGuestSession() {
        String uuid = UUID.randomUUID().toString();
        User guestUser = userRepository.save(new User(uuid));
        if (guestUser.getId() == null) {
            throw new CustomException(ErrorCode.GUEST_USER_CREATE_FAILED);
        }
        return createGuestSessionForUser(guestUser);
    }

    @Transactional
    public GuestSessionResponseDto upgradeGuestSession(String uuid, String guestToken) {
        if (uuid == null || uuid.isBlank()) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        if (guestToken == null || guestToken.isBlank() || JwtUtil.isExpired(guestToken)) {
            throw new CustomException(ErrorCode.GUEST_SESSION_UNAUTHORIZED);
        }

        String tokenUuid = JwtUtil.getUUID(guestToken);
        if (!uuid.equals(tokenUuid)) {
            throw new CustomException(ErrorCode.GUEST_SESSION_UNAUTHORIZED);
        }

        User guestUser = userRepository.findByUuid(tokenUuid)
                .orElseThrow(() -> new CustomException(ErrorCode.GUEST_SESSION_UNAUTHORIZED));
        return createGuestSessionForUser(guestUser);
    }

    @Transactional
    public GuestSessionResponseDto refreshGuestSession(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }

        Instant now = Instant.now();
        GuestSession session = guestSessionRepository.findActiveByRefreshTokenHashForUpdate(
                        hashRefreshToken(refreshToken))
                .orElseThrow(() -> new CustomException(ErrorCode.GUEST_SESSION_UNAUTHORIZED));
        if (session.isExpiredAt(now)) {
            throw new CustomException(ErrorCode.GUEST_SESSION_UNAUTHORIZED);
        }

        User guestUser = session.getUser();
        String guestToken = jwtUtil.generateGuestAccessToken(guestUser.getUuid());
        if (!isGeneratedTokenValid(guestToken)) {
            throw new CustomException(ErrorCode.GUEST_TOKEN_CREATE_FAILED);
        }

        String rotatedRefreshToken = generateRefreshToken();
        session.rotate(
                hashRefreshToken(rotatedRefreshToken),
                now,
                now.plus(GUEST_REFRESH_TOKEN_IDLE_EXPIRATION_TIME.getValue(), ChronoUnit.MILLIS)
        );
        guestSessionRepository.save(session);
        return toGuestSessionResponse(guestUser.getUuid(), guestToken, rotatedRefreshToken, session.getExpiresAt());
    }

    @Transactional
    public String revokeGuestSession(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }

        GuestSession session = guestSessionRepository.findActiveByRefreshTokenHashForUpdate(
                        hashRefreshToken(refreshToken))
                .orElseThrow(() -> new CustomException(ErrorCode.GUEST_SESSION_UNAUTHORIZED));
        session.revoke(Instant.now());
        guestSessionRepository.save(session);
        return session.getUser().getUuid();
    }

    private GuestSessionResponseDto createGuestSessionForUser(User guestUser) {
        Instant now = Instant.now();
        Instant idleExpiration = now.plus(
                GUEST_REFRESH_TOKEN_IDLE_EXPIRATION_TIME.getValue(), ChronoUnit.MILLIS);
        Instant absoluteExpiration = now.plus(
                GUEST_REFRESH_TOKEN_ABSOLUTE_EXPIRATION_TIME.getValue(), ChronoUnit.MILLIS);
        String guestToken = jwtUtil.generateGuestAccessToken(guestUser.getUuid());
        if (!isGeneratedTokenValid(guestToken)) {
            throw new CustomException(ErrorCode.GUEST_TOKEN_CREATE_FAILED);
        }

        String refreshToken = generateRefreshToken();
        GuestSession session = new GuestSession(
                guestUser,
                hashRefreshToken(refreshToken),
                now,
                idleExpiration,
                absoluteExpiration
        );
        guestSessionRepository.save(session);
        return toGuestSessionResponse(
                guestUser.getUuid(),
                guestToken,
                refreshToken,
                session.getExpiresAt()
        );
    }

    private GuestSessionResponseDto toGuestSessionResponse(
            String uuid,
            String guestToken,
            String refreshToken,
            Instant refreshTokenExpiresAt
    ) {
        return GuestSessionResponseDto.builder()
                .uuId(uuid)
                .guestToken(guestToken)
                .refreshToken(refreshToken)
                .guestTokenExpiresInSeconds(GUEST_ACCESS_TOKEN_EXPIRATION_TIME.getValue() / 1000)
                .refreshTokenExpiresAt(refreshTokenExpiresAt)
                .build();
    }

    private String generateRefreshToken() {
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private String hashRefreshToken(String refreshToken) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(refreshToken.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private boolean isGeneratedTokenValid(String token) {
        return token != null && !token.isBlank() && !"emptyString".equals(token);
    }

    public Optional<User> getUserByUUID(String uuid) {
        return userRepository.findByUuid(uuid);
    }

    @Transactional
    public SetUsernameResponseDto updateUsername(User user, String username) {
        if (user == null) {
            throw new CustomException(ErrorCode.USER_NOT_FOUND);
        }
        if (!username.equals(user.getUsername()) && userRepository.existsByUsername(username)) {
            throw new CustomException(ErrorCode.USERNAME_ALREADY_EXISTS);
        }

        user.setUsername(username);
        User updatedUser = userRepository.save(user);
        return new SetUsernameResponseDto(true, updatedUser.getUsername());
    }

    public boolean validUUID(String uuid) {
        return userRepository.existsByUuid(uuid);
    }
}
