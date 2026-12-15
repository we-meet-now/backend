package com.wemeetnow.chat_service.dto;

import com.wemeetnow.chat_service.domain.ChatRoom;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@AllArgsConstructor
public class ChatRoomWithNotReadCountDto {
    @Schema(description = "채팅방 정보")
    private ChatRoom chatRoom;

    @Schema(description = "현재 사용자가 읽지 않은 메시지 수", example = "2")
    private int isNotReadCount;

    @Schema(description = "현재 사용자를 포함한 활성 참여자 수", example = "3")
    private long participantCount;

    @Schema(description = "가장 최근 메시지 내용", example = "오늘 몇 시에 만날까요?", nullable = true)
    private String lastMessage;

    @Schema(description = "가장 최근 메시지 작성 시각", example = "2026-12-15T20:56:00", nullable = true)
    private LocalDateTime lastMessageTime;

    @Schema(description = "현재 사용자를 제외한 활성 참여자의 프로필 이미지 URL 목록(입장 순)", example = "[\"https://example.com/avatar.png\"]")
    private List<String> participantImgUrlList;
}