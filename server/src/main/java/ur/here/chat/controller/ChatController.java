package ur.here.chat.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import ur.here.chat.controller.port.ChatService;
import ur.here.chat.controller.response.ChatResponse;
import ur.here.chat.domain.ActiveTalk;
import ur.here.chat.domain.ConversationMode;
import ur.here.chat.domain.reply.ExchangeRequest;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.common.crypto.FieldCipher;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.common.quota.RequestKind;
import ur.here.common.quota.RequestQuota;
import ur.here.common.security.AuthenticatedMember;
import ur.here.memory.controller.port.MemoryConsentGate;

/**
 * 글 대화.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatService chatService;
    private final MemoryConsentGate memoryConsentGate;
    private final RequestQuota requestQuota;
    private final FieldCipher fieldCipher;
    private final ReplyBodyReader replyBodyReader;

    /** 고양이의 답을 받는다. 기억 기능이 켜져 있으면 주고받은 말도 저장한다 */
    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(AuthenticatedMember member, HttpServletRequest request) {
        UUID userId = member.getUserId();
        memoryConsentGate.requireConsent(userId);
        // 분당 요청 한도(동의 확인 뒤, AI 호출 전)
        requestQuota.use(userId, RequestKind.TEXT_REQUEST);
        boolean memoryEnabled = memoryConsentGate.isMemoryEnabled();
        // 기억 기능이 켜져 있으면 저장·복호화에 암호화 키가 필요하다
        if (memoryEnabled && !fieldCipher.isConfigured()) {
            throw new BusinessException(ErrorCode.DATA_PROTECTION_UNAVAILABLE);
        }

        JsonNode body = replyBodyReader.read(request);
        ActiveTalk activeTalk = replyBodyReader.readActiveTalk(body);
        ReplyRequest replyRequest = ReplyRequest.builder()
                .userId(userId)
                .mode(ConversationMode.CHAT)
                .activeTalk(activeTalk)
                .build();
        // 맥락 읽기 → AI 답변(필요하면 웹 검색 1번). 실패해도 위기 여부는 응답에 담긴다
        ReplyResult replyResult = chatService.reply(replyRequest);

        // history를 보낸 앱이면 서버가 대화를 저장한다(예전 앱은 직접 저장)
        Optional<Instant> assistantAt = Optional.empty();
        String historyVersion = request.getHeader(ExchangeReader.VERSION_HEADER);
        Optional<ExchangeRequest> exchangeRequest = ExchangeReader.read(body.path("history"), historyVersion);
        if (memoryEnabled && exchangeRequest.isPresent()) {
            String userText = activeTalk.latest().getContent();
            Instant savedAt = chatService.saveExchange(userId, exchangeRequest.get(), userText, replyResult.getText());
            assistantAt = Optional.of(savedAt);
        }
        ChatResponse response = ChatResponse.of(replyResult, assistantAt);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }
}
