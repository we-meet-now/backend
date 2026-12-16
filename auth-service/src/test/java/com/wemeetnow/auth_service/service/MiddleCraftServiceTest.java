package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wemeetnow.auth_service.domain.UserMiddleCraft;
import com.wemeetnow.auth_service.domain.UserMiddleStart;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.MiddleCraftCreateRequestDto;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.UserMiddleCraftRepository;
import com.wemeetnow.auth_service.repository.UserMiddleStartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MiddleCraftServiceTest {
    private UserMiddleCraftRepository craftRepository;
    private UserMiddleStartRepository startRepository;
    private MiddleCraftService service;

    @BeforeEach
    void setUp() {
        craftRepository = mock(UserMiddleCraftRepository.class);
        startRepository = mock(UserMiddleStartRepository.class);
        service = new MiddleCraftService(craftRepository, startRepository);
    }

    @Test
    void createStoresCreatorAndReturnsCreatorFlag() throws Exception {
        UUID craftId = UUID.randomUUID();
        String creatorKey = "guest:creator";
        AtomicReference<UserMiddleCraft> savedCraft = new AtomicReference<>();
        when(craftRepository.save(any())).thenAnswer(invocation -> {
            UserMiddleCraft craft = invocation.getArgument(0);
            craft.setUserMiddleCraftId(craftId);
            savedCraft.set(craft);
            return craft;
        });
        when(craftRepository.findById(craftId))
                .thenAnswer(invocation -> Optional.of(savedCraft.get()));
        when(startRepository.findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(craftId))
                .thenReturn(List.of());

        var response = service.create(MiddleCraftCreateRequestDto.builder().build(), creatorKey);

        assertThat(savedCraft.get().getCreatorParticipantKey()).isEqualTo(creatorKey);
        assertThat(response.getCraft().isCreator()).isTrue();
        assertThat(new ObjectMapper().writeValueAsString(response.getCraft()))
                .contains("\"isCreator\":true");
    }

    @Test
    void creatorCanRemoveAnotherParticipant() {
        UUID craftId = UUID.randomUUID();
        UserMiddleCraft craft = craft(craftId, "guest:creator");
        UserMiddleStart target = start(craft, "guest:participant");
        when(craftRepository.findById(craftId)).thenReturn(Optional.of(craft));
        when(startRepository.findById(target.getUserMiddleStartId())).thenReturn(Optional.of(target));

        service.deleteStart(craftId, target.getUserMiddleStartId(), "guest:creator");

        verify(startRepository).delete(target);
    }

    @Test
    void participantCannotRemoveSomeoneElse() {
        UUID craftId = UUID.randomUUID();
        UserMiddleCraft craft = craft(craftId, "guest:creator");
        UserMiddleStart target = start(craft, "guest:participant");
        when(craftRepository.findById(craftId)).thenReturn(Optional.of(craft));
        when(startRepository.findById(target.getUserMiddleStartId())).thenReturn(Optional.of(target));

        assertThatThrownBy(() ->
                service.deleteStart(craftId, target.getUserMiddleStartId(), "guest:other"))
                .isInstanceOf(CustomException.class)
                .extracting(exception -> ((CustomException) exception).getErrorCode())
                .isEqualTo(ErrorCode.MIDDLE_START_NOT_FOUND);
    }

    @Test
    void existingCraftUsesFirstParticipantAsCreatorWhenRemoving() {
        UUID craftId = UUID.randomUUID();
        UserMiddleCraft craft = craft(craftId, null);
        UserMiddleStart creatorStart = start(craft, "guest:creator");
        UserMiddleStart target = start(craft, "guest:participant");
        when(craftRepository.findById(craftId)).thenReturn(Optional.of(craft));
        when(startRepository.findById(target.getUserMiddleStartId())).thenReturn(Optional.of(target));
        when(startRepository.findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(craftId))
                .thenReturn(List.of(creatorStart, target));

        service.deleteStart(craftId, target.getUserMiddleStartId(), "guest:creator");

        assertThat(craft.getCreatorParticipantKey()).isEqualTo("guest:creator");
        verify(startRepository).delete(target);
    }

    @Test
    void existingCraftReportsFirstParticipantAsCreator() {
        UUID craftId = UUID.randomUUID();
        UserMiddleCraft craft = craft(craftId, null);
        UserMiddleStart creatorStart = start(craft, "guest:creator");
        UserMiddleStart otherStart = start(craft, "guest:participant");
        when(craftRepository.findById(craftId)).thenReturn(Optional.of(craft));
        when(startRepository.findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(craftId))
                .thenReturn(List.of(creatorStart, otherStart));

        var response = service.get(craftId, "guest:creator");

        assertThat(response.getCraft().isCreator()).isTrue();
    }

    private UserMiddleCraft craft(UUID craftId, String creatorKey) {
        UserMiddleCraft craft = new UserMiddleCraft();
        craft.setUserMiddleCraftId(craftId);
        craft.setCreatorParticipantKey(creatorKey);
        return craft;
    }

    private UserMiddleStart start(UserMiddleCraft craft, String participantKey) {
        UserMiddleStart start = new UserMiddleStart();
        start.setUserMiddleStartId(UUID.randomUUID());
        start.setUserMiddleCraft(craft);
        start.setInpUserId(participantKey);
        return start;
    }
}
