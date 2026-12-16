package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.UserMiddleCraft;
import com.wemeetnow.auth_service.domain.UserMiddleStart;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.MiddleCraftCreateRequestDto;
import com.wemeetnow.auth_service.dto.MiddleCraftDetailResponseDto;
import com.wemeetnow.auth_service.dto.MiddleCraftResponseDto;
import com.wemeetnow.auth_service.dto.MiddleCraftUpdateRequestDto;
import com.wemeetnow.auth_service.dto.MiddleStartRequestDto;
import com.wemeetnow.auth_service.dto.MiddleStartResponseDto;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.UserMiddleCraftRepository;
import com.wemeetnow.auth_service.repository.UserMiddleStartRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MiddleCraftService {
    private static final int MAX_STARTS = 10;

    private final UserMiddleCraftRepository craftRepository;
    private final UserMiddleStartRepository startRepository;

    @Transactional
    public MiddleCraftDetailResponseDto create(
            MiddleCraftCreateRequestDto request,
            String creatorParticipantKey
    ) {
        UserMiddleCraft craft = new UserMiddleCraft();
        craft.setCreatorParticipantKey(creatorParticipantKey);
        applyCraft(craft, request.getDestName(), request.getDestAddr(), request.getDestLat(),
                request.getDestLng(), request.getDestPlaceUrl());
        craftRepository.save(craft);

        if (request.getStart() != null) {
            createStart(craft.getUserMiddleCraftId(), request.getStart(), creatorParticipantKey);
        }
        return get(craft.getUserMiddleCraftId(), creatorParticipantKey);
    }

    public MiddleCraftDetailResponseDto get(UUID craftId, String participantKey) {
        UserMiddleCraft craft = findCraft(craftId);
        List<UserMiddleStart> craftStarts = startRepository
                .findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(craftId);
        String creatorParticipantKey = getCreatorParticipantKey(craft, craftStarts);
        List<MiddleStartResponseDto> starts = craftStarts
                .stream()
                .map(start -> toStartResponse(start, participantKey))
                .toList();
        return MiddleCraftDetailResponseDto.builder()
                .craft(toCraftResponse(
                        craft,
                        participantKey != null && participantKey.equals(creatorParticipantKey)
                ))
                .starts(starts)
                .build();
    }

    @Transactional
    public MiddleCraftResponseDto update(UUID craftId, MiddleCraftUpdateRequestDto request) {
        if (request == null) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        UserMiddleCraft craft = findCraft(craftId);
        applyCraft(craft, request.getDestName(), request.getDestAddr(), request.getDestLat(),
                request.getDestLng(), request.getDestPlaceUrl());
        return toCraftResponse(craft, false);
    }

    @Transactional
    public void delete(UUID craftId) {
        findCraft(craftId);
        startRepository.deleteAllByUserMiddleCraft_UserMiddleCraftId(craftId);
        craftRepository.deleteById(craftId);
    }

    @Transactional
    public MiddleStartResponseDto createStart(
            UUID craftId,
            MiddleStartRequestDto request,
            String participantKey
    ) {
        UserMiddleCraft craft = findCraft(craftId);
        List<UserMiddleStart> craftStarts = startRepository
                .findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(craftId);
        if (craftStarts.size() >= MAX_STARTS) {
            throw new CustomException(ErrorCode.MIDDLE_START_LIMIT_EXCEEDED);
        }
        if (craft.getCreatorParticipantKey() == null) {
            craft.setCreatorParticipantKey(getCreatorParticipantKey(craft, craftStarts));
            if (craft.getCreatorParticipantKey() == null && craftStarts.isEmpty()) {
                craft.setCreatorParticipantKey(participantKey);
            }
        }
        validateStart(request);
        UserMiddleStart start = new UserMiddleStart();
        start.setUserMiddleCraft(craft);
        applyStart(start, request);
        UserMiddleStart saved = startRepository.save(start);
        saved.setInpUserId(participantKey);
        startRepository.save(saved);
        return toStartResponse(saved, participantKey);
    }

    @Transactional
    public MiddleStartResponseDto updateStart(
            UUID craftId,
            UUID startId,
            MiddleStartRequestDto request,
            String participantKey
    ) {
        UserMiddleStart start = findStart(craftId, startId);
        if (participantKey == null || !participantKey.equals(start.getInpUserId())) {
            throw new CustomException(ErrorCode.MIDDLE_START_NOT_FOUND);
        }
        validateStart(request);
        applyStart(start, request);
        return toStartResponse(start, participantKey);
    }

    @Transactional
    public void deleteStart(UUID craftId, UUID startId, String participantKey) {
        UserMiddleCraft craft = findCraft(craftId);
        UserMiddleStart start = findStart(craftId, startId);
        String creatorParticipantKey = craft.getCreatorParticipantKey();
        if (creatorParticipantKey == null) {
            List<UserMiddleStart> craftStarts = startRepository
                    .findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(craftId);
            creatorParticipantKey = getCreatorParticipantKey(craft, craftStarts);
            if (creatorParticipantKey != null) {
                craft.setCreatorParticipantKey(creatorParticipantKey);
            }
        }
        boolean ownsStart = participantKey != null && participantKey.equals(start.getInpUserId());
        boolean isCreator = participantKey != null && participantKey.equals(creatorParticipantKey);
        if (!ownsStart && !isCreator) {
            throw new CustomException(ErrorCode.MIDDLE_START_NOT_FOUND);
        }
        startRepository.delete(start);
    }

    private UserMiddleCraft findCraft(UUID craftId) {
        return craftRepository.findById(craftId)
                .orElseThrow(() -> new CustomException(ErrorCode.MIDDLE_CRAFT_NOT_FOUND));
    }

    private UserMiddleStart findStart(UUID craftId, UUID startId) {
        UserMiddleStart start = startRepository.findById(startId)
                .orElseThrow(() -> new CustomException(ErrorCode.MIDDLE_START_NOT_FOUND));
        if (!start.getUserMiddleCraft().getUserMiddleCraftId().equals(craftId)) {
            throw new CustomException(ErrorCode.MIDDLE_START_NOT_FOUND);
        }
        return start;
    }

    private String getCreatorParticipantKey(UserMiddleCraft craft, List<UserMiddleStart> craftStarts) {
        if (craft.getCreatorParticipantKey() != null) return craft.getCreatorParticipantKey();
        return craftStarts.stream()
                .map(UserMiddleStart::getInpUserId)
                .filter(participantKey -> participantKey != null && !participantKey.isBlank())
                .findFirst()
                .orElse(null);
    }

    private void validateStart(MiddleStartRequestDto request) {
        if (request == null || blank(request.getUserNickname())) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        if (request.getUserNickname().length() > 100 || request.getUserRoadAddress().length() > 200) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        if (request.getTravelTime() != null && request.getTravelTime() < 0) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }

    private void applyCraft(
            UserMiddleCraft craft,
            String destName,
            String destAddr,
            String destLat,
            String destLng,
            String destPlaceUrl
    ) {
        craft.setDestName(limit(destName, 50));
        craft.setDestAddr(limit(destAddr, 200));
        craft.setDestLat(decimal(destLat));
        craft.setDestLng(decimal(destLng));
        craft.setDestPlaceUrl(limit(destPlaceUrl, 500));
    }

    private void applyStart(UserMiddleStart start, MiddleStartRequestDto request) {
        start.setUserNickname(limit(request.getUserNickname().trim(), 100));
        start.setUserZipCode(limit(request.getUserZipCode(), 6));
        start.setUserAddrCity(limit(request.getUserAddrCity(), 50));
        start.setUserAddrGu(limit(request.getUserAddrGu(), 50));
        start.setUserRoadAddress(blank(request.getUserRoadAddress())
                ? null
                : limit(request.getUserRoadAddress().trim(), 200));
        start.setUserJibunAddress(limit(request.getUserJibunAddress(), 200));
        start.setUserDetailAddr(limit(request.getUserDetailAddr(), 200));
        start.setUserExtraAddr(limit(request.getUserExtraAddr(), 100));
        start.setUserBcode(limit(request.getUserBcode(), 10));
        start.setTravelTime(request.getTravelTime());
    }

    private MiddleCraftResponseDto toCraftResponse(UserMiddleCraft craft, boolean isCreator) {
        return MiddleCraftResponseDto.builder()
                .craftId(craft.getUserMiddleCraftId())
                .destName(craft.getDestName())
                .destAddr(craft.getDestAddr())
                .destLat(stringValue(craft.getDestLat()))
                .destLng(stringValue(craft.getDestLng()))
                .destPlaceUrl(craft.getDestPlaceUrl())
                .creator(isCreator)
                .build();
    }

    private MiddleStartResponseDto toStartResponse(UserMiddleStart start, String participantKey) {
        return MiddleStartResponseDto.builder()
                .startId(start.getUserMiddleStartId())
                .craftId(start.getUserMiddleCraft().getUserMiddleCraftId())
                .userNickname(start.getUserNickname())
                .userZipCode(start.getUserZipCode())
                .userAddrCity(start.getUserAddrCity())
                .userAddrGu(start.getUserAddrGu())
                .userRoadAddress(start.getUserRoadAddress())
                .userJibunAddress(start.getUserJibunAddress())
                .userDetailAddr(start.getUserDetailAddr())
                .userExtraAddr(start.getUserExtraAddr())
                .userBcode(start.getUserBcode())
                .travelTime(start.getTravelTime())
                .mine(participantKey != null && participantKey.equals(start.getInpUserId()))
                .build();
    }

    private BigDecimal decimal(String value) {
        if (blank(value)) return null;
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }

    private String stringValue(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private String limit(String value, int maxLength) {
        if (value == null) return null;
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
