package ur.here.chat.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ur.here.chat.controller.port.LiveTalkService;
import ur.here.chat.domain.ChatMessage;
import ur.here.chat.domain.context.ConversationContext;
import ur.here.chat.domain.live.LiveStartup;
import ur.here.chat.domain.reply.ReplyRequest;
import ur.here.chat.domain.reply.ReplyResult;
import ur.here.chat.service.context.CompanionPromptBuilder;
import ur.here.chat.service.context.ConversationContextLoader;
import ur.here.chat.service.live.LiveSessionWriter;
import ur.here.chat.service.live.LiveStartupLoader;
import ur.here.chat.service.reply.ReplyMaker;
import ur.here.common.exception.BusinessException;
import ur.here.common.exception.ErrorCode;
import ur.here.member.controller.port.MemberService;
import ur.here.member.domain.dto.CompanionProfile;
import ur.here.memory.controller.port.MemoryConsentGate;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.voice.controller.port.VoiceCallStartService;
import ur.here.voice.domain.dto.LiveSessionRequest;
import ur.here.voice.domain.dto.StartedCallResult;

/**
 * 음성 통화 보조. 통화 시작 준비는 live 패키지, 맥락은 context 패키지, 위임한 답은 reply 패키지가 한다.
 */
@Service
@RequiredArgsConstructor
public class LiveTalkServiceImpl implements LiveTalkService {

    private final LiveStartupLoader liveStartupLoader;
    private final LiveSessionWriter liveSessionWriter;
    private final ConversationContextLoader conversationContextLoader;
    private final CompanionPromptBuilder companionPromptBuilder;
    private final ReplyMaker replyMaker;
    private final MemberService memberService;
    private final MemoryConsentGate memoryConsentGate;
    private final VoiceCallStartService voiceCallStartService;

    @Override
    public LiveStartup loadStartup(UUID userId) {
        return liveStartupLoader.load(userId);
    }

    @Override
    public StartedCallResult startCall(UUID userId, UUID callId, LiveStartup startup, String sdpOffer,
            Optional<Integer> dataChannelId) {
        CompanionProfile profile = memberService.findCompanionProfile(userId);
        LiveSessionRequest sessionRequest = liveSessionWriter.write(profile, startup, sdpOffer, dataChannelId);
        return voiceCallStartService.start(userId, callId, sessionRequest);
    }

    @Override
    public Map<String, Object> findTurnContext(UUID userId, List<ChatMessage> messages,
            List<PendingTurnRequest> pendingTurns) {
        ConversationContext context = loadContext(userId, messages, pendingTurns);
        // 맥락을 모으는 사이 동의를 철회했으면 기억을 내보내지 않는다
        memoryConsentGate.requireConsent(userId);
        return companionPromptBuilder.liveTurnContext(context, messages);
    }

    @Override
    public ReplyResult delegate(ReplyRequest replyRequest) {
        return replyMaker.reply(replyRequest);
    }

    private ConversationContext loadContext(UUID userId, List<ChatMessage> messages,
            List<PendingTurnRequest> pendingTurns) {
        try {
            return conversationContextLoader.load(userId, messages, pendingTurns);
        } catch (BusinessException e) {
            throw new BusinessException(ErrorCode.LIVE_CONTEXT_UNAVAILABLE, e);
        }
    }
}
