package com.wemeetnow.chat_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class EnterRoomRequestDto {
    @Schema(
            description = "입장하고 채팅 내역을 조회할 채팅방 ID. UUID나 userId는 전달하지 않습니다.",
            example = "501",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    private Long roomId;

    @Schema(
            description = "채팅방 입장코드. 아직 참여자가 아닌 로그인 사용자가 코드와 roomId가 일치하면 참여자로 등록됩니다.",
            example = "12071632",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String enterCode;
}
