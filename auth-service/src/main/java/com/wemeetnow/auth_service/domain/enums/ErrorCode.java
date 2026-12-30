package com.wemeetnow.auth_service.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    // 공통 에러
    INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "4000", "유효하지 않은 입력값입니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "5000", "서버 내부 오류가 발생했습니다."),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "4010", "요청이 잘못됐습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "4010", "유효한 사용자 인증이 필요합니다."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "4040", "요청한 사용자를 찾을 수 없습니다."),
    USER_PLACE_NOT_FOUND(HttpStatus.NOT_FOUND, "4040", "저장된 장소를 찾을 수 없습니다."),
    GOOGLE_CALENDAR_NOT_CONNECTED(HttpStatus.CONFLICT, "4090", "Google 캘린더를 다시 연결해 주세요."),
    GOOGLE_CALENDAR_CONFIGURATION_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "5000", "Google 캘린더 연동이 설정되지 않았습니다. 관리자에게 문의해 주세요."),
    GOOGLE_OAUTH_CLIENT_ERROR(HttpStatus.BAD_GATEWAY, "5020", "Google OAuth 클라이언트 설정을 확인해 주세요."),
    GOOGLE_OAUTH_CODE_INVALID(HttpStatus.BAD_REQUEST, "4000", "Google 인증이 만료되었거나 이미 사용되었습니다. 다시 연결해 주세요."),
    GOOGLE_OAUTH_REFRESH_TOKEN_MISSING(HttpStatus.BAD_GATEWAY, "5020", "Google에서 오프라인 연결 권한을 받지 못했습니다. 다시 연결해 주세요."),
    GOOGLE_CALENDAR_SCOPE_MISSING(HttpStatus.BAD_REQUEST, "4000", "Google 캘린더 읽기 및 쓰기 권한에 동의한 후 다시 연결해 주세요."),
    GOOGLE_CALENDAR_EVENT_NOT_FOUND(HttpStatus.NOT_FOUND, "4040", "일정을 찾을 수 없습니다."),
    GOOGLE_CALENDAR_CONFLICT(HttpStatus.CONFLICT, "4090", "Google에서 더 최근에 변경된 일정입니다. 새로고침 후 다시 확인해 주세요."),
    GOOGLE_CALENDAR_API_DISABLED(HttpStatus.BAD_GATEWAY, "5020", "Google Cloud 프로젝트에서 Google Calendar API를 사용 설정해 주세요."),
    GOOGLE_CALENDAR_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "4290", "Google 캘린더 요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."),
    GOOGLE_CALENDAR_ERROR(HttpStatus.BAD_GATEWAY, "5020", "Google 캘린더에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    USERNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "4090", "이미 사용 중인 username입니다."),
    FRIEND_RELATIONSHIP_NOT_FOUND(HttpStatus.NOT_FOUND, "4041", "친구 관계를 찾을 수 없습니다."),
    FRIEND_INVITATION_NOT_FOUND(HttpStatus.NOT_FOUND, "4042", "수락할 친구 초대를 찾을 수 없습니다."),
    FRIEND_ALREADY_EXISTS(HttpStatus.CONFLICT, "4090", "이미 친구이거나 친구 초대가 존재하는 사용자입니다."),
    // 게스트 인증 관련 에러
    GUEST_USER_CREATE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "5051", "게스트 토큰 생성 중 사용자 생성에 실패했습니다."),
    GUEST_TOKEN_CREATE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "5050", "게스트 토큰 생성에 실패했습니다."),
    GUEST_SESSION_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "4010", "게스트 세션이 유효하지 않거나 만료되었습니다."),
    MIDDLE_CRAFT_NOT_FOUND(HttpStatus.NOT_FOUND, "4043", "공유 공간을 찾을 수 없습니다."),
    MIDDLE_START_NOT_FOUND(HttpStatus.NOT_FOUND, "4044", "출발지 정보를 찾을 수 없습니다."),
    MIDDLE_START_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "4001", "공유 공간의 참여자는 최대 10명입니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
