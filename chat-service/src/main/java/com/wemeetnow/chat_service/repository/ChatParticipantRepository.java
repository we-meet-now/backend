package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.ChatParticipant;
import com.wemeetnow.chat_service.domain.ChatRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatParticipantRepository extends JpaRepository<ChatParticipant, Long> {
    @Query(value = """
        SELECT cp.user_id
        FROM chat_participant cp
        WHERE cp.chat_room_id = :roomId
          AND cp.use_yn = 'Y'
          AND EXISTS (
              SELECT 1
              FROM chat_participant requesting_user
              WHERE requesting_user.chat_room_id = :roomId
                AND requesting_user.user_id = :userId
                AND requesting_user.use_yn = 'Y'
          )
        ORDER BY cp.inp_date ASC, cp.chat_participant_id ASC
        """, nativeQuery = true)
    List<Long> findByChatRoomId(@Param("roomId") Long roomId, @Param("userId") Long userId);

    @Modifying
    @Query("UPDATE ChatParticipant cp SET cp.useYn = 'N', cp.mdfyUserId = :mdfyUserId, " +
            "cp.mdfyDate = CURRENT_TIMESTAMP " +
            "WHERE cp.chatRoomId = :roomId AND cp.userId = :userId")
    void deleteByChatRoomIdAndUserId(
            @Param("roomId") Long roomId,
            @Param("userId") Long userId,
            @Param("mdfyUserId") String mdfyUserId);

    @Modifying
    @Query("UPDATE ChatParticipant cp SET cp.useYn = 'N', cp.mdfyUserId = :mdfyUserId, " +
            "cp.mdfyDate = CURRENT_TIMESTAMP " +
            "WHERE cp.chatRoomId = :roomId AND cp.userId IN :userIds AND cp.useYn = 'Y'")
    int removeByChatRoomIdAndUserIds(
            @Param("roomId") Long roomId,
            @Param("userIds") List<Long> userIds,
            @Param("mdfyUserId") String mdfyUserId);

    @Query("SELECT cp FROM ChatParticipant cp WHERE cp.chatRoomId = :roomId AND cp.useYn = 'Y'")
    List<ChatParticipant> findByAnonymousChatRoomId(Long roomId);

    @Query("SELECT CASE WHEN COUNT(cp) > 0 THEN true ELSE false END FROM ChatParticipant cp WHERE cp.chatRoomId = :roomId AND cp.userId = :userId AND cp.useYn = 'Y'")
    boolean existsByChatRoomIdAndUserId(Long roomId, Long userId);

    java.util.Optional<ChatParticipant> findFirstByChatRoomIdAndUserId(Long chatRoomId, Long userId);

    long countByChatRoomIdAndUseYn(Long chatRoomId, char useYn);

    @Query("""
            SELECT cp FROM ChatParticipant cp
            WHERE cp.chatRoomId = :roomId
              AND cp.useYn = 'Y'
            ORDER BY cp.inpDate ASC, cp.chatParticipantId ASC
            """)
    List<ChatParticipant> findActiveParticipantsByRoomIdInJoinOrder(@Param("roomId") Long roomId);
}
