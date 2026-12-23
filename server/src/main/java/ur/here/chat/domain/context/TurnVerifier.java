package ur.here.chat.domain.context;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import ur.here.chat.domain.ChatMessage;
import ur.here.common.safety.CrisisSignal;

/**
 * 대화 분석 AI의 답이 실제 대화와 맞는지 하나씩 확인한다. 뒤의 판단이 앞의 결과를 쓰므로 순서를 지킨다.
 */
final class TurnVerifier {

    /** 분석할 때 보는 최근 말 수 */
    static final int RECENT_MESSAGES = 8;
    /** 말 하나에서 분석하는 글자 수(뒤에서부터) */
    static final int RECENT_MESSAGE_CHARS = 2000;
    private static final int MAX_DETAIL_CHARS = 48;
    private static final int MAX_SUBJECT_CHARS = 64;
    private static final Set<String> QUOTE_PAIRS = Set.of("\"\"", "''", "“”", "‘’");
    private static final Pattern LETTER = Pattern.compile("[가-힣A-Za-z0-9]");
    private static final Pattern LINE_BREAK = Pattern.compile("\\r?\\n");
    // 지시문에 들어가는 값이라 글자와 몇 가지 부호만 받는다
    private static final Pattern DETAIL = Pattern.compile("[\\p{L}\\p{N} ·'’()-]+");
    private static final Pattern SUBJECT = Pattern.compile("[\\p{L}\\p{N} ,·'’()-]+");
    /** 위기 대화에서는 화제를 바꾸거나 생각을 보태라고 하지 않는다 */
    private static final Set<TurnCue> BLOCKED_IN_CRISIS = Set.of(TurnCue.PIVOT, TurnCue.PRESS_AGREE, TurnCue.DECLINE,
            TurnCue.STORY, TurnCue.PERSPECTIVE, TurnCue.LISTEN);
    /** 바로 앞에 AI의 말이 있어야 하는 신호 */
    private static final Set<TurnCue> AFTER_ASSISTANT = Set.of(TurnCue.ENGAGED, TurnCue.PIVOT, TurnCue.PRESS_AGREE);
    private static final Set<TurnCue> LISTENING_CUES = Set.of(TurnCue.STORY, TurnCue.ENGAGED, TurnCue.PERSPECTIVE,
            TurnCue.PRESS_AGREE);

    private final AnalyzedTurn answer;
    private final List<ChatMessage> messages;
    private final List<ChatMessage> recent;
    private final ChatMessage latest;
    private final String evidence;
    private final boolean evidenceFound;
    private final boolean crisis;

    /** 확인하면서 바뀌는 값 */
    private Optional<TurnCue> turnCue;
    private Optional<TurnStyle> turnStyle = Optional.empty();

    TurnVerifier(AnalyzedTurn answer, List<ChatMessage> messages) {
        this.answer = answer;
        this.messages = messages;
        this.recent = recentOf(messages);
        this.latest = recent.getLast();
        this.evidence = withoutQuotes(answer.getEvidence());
        this.evidenceFound = !evidence.isEmpty() && latest.getContent().contains(evidence);
        this.crisis = messages.stream().anyMatch(TurnVerifier::isCrisis);
        this.turnCue = answer.getTurnCue();
    }

    /** 분석에 보내는 최근 말들 */
    static List<ChatMessage> recentOf(List<ChatMessage> messages) {
        int start = Math.max(0, messages.size() - RECENT_MESSAGES);
        return messages.subList(start, messages.size()).stream()
                .map(message -> message.keepLast(RECENT_MESSAGE_CHARS))
                .toList();
    }

    TurnAnalysis verify() {
        // AI 분석 결과를 그대로 믿지 않고 대화 기록과 맞는지 검증한다. 거절은 앞에 AI 말이 있어야 성립
        if (isCue(TurnCue.DECLINE) && !hasAssistant(recent)) {
            turnCue = Optional.empty();
        }
        boolean newTopic = answer.isNewTopic() && !isCue(TurnCue.DECLINE) && recent.size() > 1;
        checkCue(newTopic);

        int activeTurns = countActiveTurns();
        // 위기 신호가 있으면 듣는 쪽 신호(동기·질문 넘김·농담)를 모두 끈다
        boolean listening = !crisis && turnCue.map(LISTENING_CUES::contains).orElse(true);
        boolean motiveDiscussed = listening && answer.isMotiveDiscussed();
        chooseStyle(newTopic, activeTurns, listening, motiveDiscussed);

        boolean questionAnswerable = listening || (!crisis && isCue(TurnCue.DECLINE));
        boolean questionSkipped = questionAnswerable && answer.isQuestionSkipped() && isPreviousAssistant();
        // 화제가 바뀌었으면 이전 화제의 후속 질문은 버린다
        boolean subjectChanged = newTopic || activeTurns > 0 || isCue(TurnCue.PIVOT) || isCue(TurnCue.DECLINE);
        String openDetail = findOpenDetail(listening);
        String nextSubject = findNextSubject();
        return TurnAnalysis.builder()
                .newTopic(newTopic)
                .turnCue(turnCue)
                .turnStyle(turnStyle)
                .openDetail(openDetail)
                .nextSubject(nextSubject)
                .activeTurns(activeTurns)
                .motiveDiscussed(motiveDiscussed)
                .questionSkipped(questionSkipped)
                .experienceAsked(answer.isExperienceAsked() && !crisis)
                .toneGuidance(evidenceFound ? answer.getToneGuidance().strip() : "")
                .followUpQuestions(subjectChanged ? List.of() : answer.getFollowUpQuestions())
                .build();
    }

    /** 앞뒤 대화와 맞지 않는 신호를 뺀다 */
    private void checkCue(boolean newTopic) {
        boolean needsAssistant = turnCue.map(AFTER_ASSISTANT::contains).orElse(false);
        if (needsAssistant && (newTopic || !isPreviousAssistant())) {
            turnCue = Optional.empty();
        }
        if (isCue(TurnCue.PIVOT) && !hasSharedTalk()) {
            turnCue = Optional.empty();
        }
        boolean blocked = turnCue.map(BLOCKED_IN_CRISIS::contains).orElse(false);
        if (crisis && blocked) {
            turnCue = Optional.empty();
        }
    }

    /** 이번 말과 바로 앞말보다 먼저, AI의 말에 회원이 답한 적이 있는지 */
    private boolean hasSharedTalk() {
        for (int i = 0; i + 1 < recent.size() - 2; i++) {
            if (!recent.get(i).isUser() && recent.get(i + 1).isUser()) {
                return true;
            }
        }
        return false;
    }

    /** 화제를 끊은 말부터 센 말 수. 그 말을 찾지 못했거나 그 뒤에 AI가 답한 적이 없으면 0 */
    private int countActiveTurns() {
        String topicBreak = answer.getTopicBreak();
        if (crisis || topicBreak.isBlank()) {
            return 0;
        }
        List<ChatMessage> recentAsWritten = messages.subList(messages.size() - recent.size(), messages.size());
        int lastIndex = recent.size() - 1;
        for (int i = lastIndex - 1; i >= 0; i--) {
            ChatMessage message = recentAsWritten.get(i);
            if (message.isUser() && message.getContent().equals(topicBreak)) {
                List<ChatMessage> laterMessages = recent.subList(i + 1, lastIndex);
                boolean answered = hasAssistant(laterMessages);
                return answered ? recent.size() - i : 0;
            }
        }
        return 0;
    }

    private void chooseStyle(boolean newTopic, int activeTurns, boolean listening, boolean motiveDiscussed) {
        // 진지함이 가장 우선
        if (!crisis && isStyle(AnalyzedStyle.SERIOUS)) {
            turnStyle = Optional.of(TurnStyle.SERIOUS);
            return;
        }
        if (!listening) {
            return;
        }
        boolean followingJoke = answer.isPreviousWit() && hasAssistant(recent);
        boolean jokeRequested = isStyle(AnalyzedStyle.JOKE_REQUEST);
        boolean playful = answer.getStyle().map(AnalyzedStyle::isPlayful).orElse(false);
        boolean requestedReply = jokeRequested && (turnCue.isEmpty() || isCue(TurnCue.ENGAGED));
        boolean newMaterial = isCue(TurnCue.STORY) || isCue(TurnCue.PERSPECTIVE) || requestedReply;

        // 농담은 새 이야깃거리가 있고, 직전 농담을 이어 가는 게 아니며(요청은 예외), 다른 답이 필요 없을 때만
        boolean jokeAllowed = playful && newMaterial && (!followingJoke || jokeRequested);
        boolean otherReplyNeeded = motiveDiscussed || answer.isExperienceAsked() || answer.isQuestionSkipped();
        boolean jokeCandidate = jokeAllowed && !otherReplyNeeded;
        String quote = jokeCandidate ? findQuote(newTopic, activeTurns) : "";
        if (jokeCandidate && isJokeMaterial(quote)) {
            if (requestedReply) {
                turnCue = Optional.of(TurnCue.PERSPECTIVE);
            }
            boolean spontaneous = isStyle(AnalyzedStyle.SITUATIONAL_WIT);
            turnStyle = Optional.of(spontaneous ? TurnStyle.SITUATIONAL_WIT : TurnStyle.WIT);
            return;
        }
        // 농담을 못 하는 장난스러운 턴은 담백하게 답한다
        if (followingJoke || (playful && !newMaterial)) {
            turnStyle = Optional.of(TurnStyle.PLAIN);
        }
    }

    /** 농담의 근거로 옮긴 말 중 실제로 방금 한 말. 없으면 빈 글자 */
    private String findQuote(boolean newTopic, int activeTurns) {
        if (evidenceFound) {
            return evidence;
        }
        if (!isStyle(AnalyzedStyle.SITUATIONAL_WIT) || newTopic || activeTurns > 0) {
            return "";
        }
        // 반전은 회원이 이어서 한 두 마디를 줄바꿈으로 옮겨 오기도 한다. 두 마디가 모두 그대로여야 한다
        String[] lines = LINE_BREAK.split(evidence, -1);
        if (lines.length != 2) {
            return "";
        }
        String setup = lines[0].strip();
        String reveal = lines[1].strip();
        String previousUserText = findPreviousUserText();
        boolean sameWords = !setup.isEmpty() && setup.equals(previousUserText) && reveal.equals(latest.getContent());
        return sameWords ? reveal : "";
    }

    private static boolean isJokeMaterial(String quote) {
        return LETTER.matcher(quote).find() && !CasualOpening.isIn(quote);
    }

    private String findPreviousUserText() {
        for (int i = recent.size() - 2; i >= 0; i--) {
            ChatMessage message = recent.get(i);
            if (message.isUser()) {
                return message.getContent();
            }
        }
        return "";
    }

    private String findOpenDetail(boolean listening) {
        String detail = answer.getOpenDetail().strip();
        boolean askable = turnStyle.isEmpty() || turnStyle.get() == TurnStyle.WIT;
        boolean usable = detail.length() <= MAX_DETAIL_CHARS && DETAIL.matcher(detail).matches();
        return askable && listening && isCue(TurnCue.STORY) && usable ? detail : "";
    }

    private String findNextSubject() {
        String subject = answer.getNextSubject().strip();
        boolean needed = turnStyle.isEmpty() && (isCue(TurnCue.PIVOT) || isCue(TurnCue.PERSPECTIVE));
        boolean usable = subject.length() <= MAX_SUBJECT_CHARS && SUBJECT.matcher(subject).matches();
        return needed && usable ? subject : "";
    }

    private boolean isPreviousAssistant() {
        return recent.size() > 1 && !recent.get(recent.size() - 2).isUser();
    }

    private boolean isCue(TurnCue cue) {
        return turnCue.equals(Optional.of(cue));
    }

    private boolean isStyle(AnalyzedStyle style) {
        return answer.getStyle().equals(Optional.of(style));
    }

    private static boolean hasAssistant(List<ChatMessage> messages) {
        return messages.stream().anyMatch(message -> !message.isUser());
    }

    private static boolean isCrisis(ChatMessage message) {
        String content = message.getContent();
        return message.isUser() ? CrisisSignal.isIn(content) : CrisisSignal.isGuidedIn(content);
    }

    /** AI가 옮긴 말 앞뒤에 붙이는 따옴표 한 쌍을 뺀다 */
    private static String withoutQuotes(String evidence) {
        String quoted = evidence.strip();
        if (quoted.length() < 2) {
            return quoted;
        }
        String ends = quoted.substring(0, 1) + quoted.substring(quoted.length() - 1);
        return QUOTE_PAIRS.contains(ends) ? quoted.substring(1, quoted.length() - 1).strip() : quoted;
    }
}
