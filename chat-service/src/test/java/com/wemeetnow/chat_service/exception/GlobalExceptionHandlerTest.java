package com.wemeetnow.chat_service.exception;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {
    @Test
    void unexpectedErrorsDoNotExposeInternalDetails() {
        var response = new GlobalExceptionHandler()
                .handleException(new IllegalStateException("sensitive database detail"));

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("서버 오류가 발생했습니다.");
    }
}
