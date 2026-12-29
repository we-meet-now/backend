package com.wemeetnow.chat_service.repository;

import com.wemeetnow.chat_service.domain.Chat;
import com.wemeetnow.chat_service.domain.enums.ChatType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ChatRepository extends JpaRepository<Chat, Long> {

    @Query("SELECT c FROM Chat c " +
            "JOIN ChatParticipant cp ON c.chatRoomId = cp.chatRoomId " +
            "WHERE c.chatRoomId = :roomId " +
            "AND cp.userId = :userId " +
            "AND cp.useYn = 'Y' " +
            "ORDER BY c.inpDate ASC, c.chatId ASC")
    List<Chat> findByChatRoomIdAndUserId(@Param("roomId") Long roomId, @Param("userId") Long userId);


    @Query("SELECT c FROM Chat c WHERE c.chatRoomId = :roomId " +
            "AND c.inpDate <= :now " +
            "AND c.chatId NOT IN (" +
            "   SELECT cr.chatId FROM ChatRead cr WHERE cr.userId = :userId" +
            ")")
    List<Chat> findUnreadChatsForUser(@Param("roomId") Long roomId,
                                      @Param("userId") Long userId,
                                      @Param("now") LocalDateTime now);

    @Query("SELECT COUNT(c) FROM Chat c WHERE c.chatRoomId = :roomId " +
            "AND (c.chatType IS NULL OR c.chatType <> com.wemeetnow.chat_service.domain.enums.ChatType.ENTER) " +
            "AND c.chatId NOT IN (" +
            "SELECT cr.chatId FROM ChatRead cr WHERE cr.userId = :userId)")
    int countNotReadByRoomIdAndUserId(@Param("roomId") Long roomId, @Param("userId") Long userId);

    Optional<Chat> findFirstByChatRoomIdAndDeleteYnOrderByInpDateDescChatIdDesc(
            Long chatRoomId,
            char deleteYn
    );

    boolean existsByChatRoomIdAndUserIdAndChatType(Long chatRoomId, Long userId, ChatType chatType);
}
