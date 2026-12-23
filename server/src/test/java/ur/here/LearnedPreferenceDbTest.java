package ur.here;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ur.here.common.crypto.EncryptedField;
import ur.here.memory.controller.port.LearnedPreferenceService;
import ur.here.memory.domain.ConversationMemory;
import ur.here.memory.domain.LearnedPreferences;
import ur.here.memory.domain.dto.PendingTurnRequest;
import ur.here.memory.domain.enums.PreferenceKey;
import ur.here.memory.domain.enums.PreferenceKind;
import ur.here.memory.domain.enums.PreferenceValue;

/**
 * 대화에서 배운 선호의 저장·조회·지우기. 저장은 앱처럼 대화 저장 API로 하고, 조회는 서비스로 확인한다.
 */
class LearnedPreferenceDbTest extends MemoryApiDbTest {

    private static final String LISTEN_FIRST = "앞으로는 조언부터 하지 말고 그냥 들어줘.";
    private static final String ADVICE_WELCOME = "저는 해결책을 먼저 알려 주시는 게 좋아요.";
    private static final String FORGET_SUPPORT = "조언에 대한 선호는 이제 잊어줘.";
    private static final String LIKED_ADVICE = "방법을 정리해 주니까 도움 됐어.";
    private static final String LIKED_LISTENING = "그냥 들어줘서 한결 편했어.";
    private static final Duration DAY = Duration.ofDays(1);
    private static final Instant AN_HOUR_AGO = NOW.minus(Duration.ofHours(1));

    @Autowired
    private LearnedPreferenceService learnedPreferenceService;

    @BeforeEach
    void agree() {
        insertConsent(userId, CONSENT_VERSION);
    }

    // ── 저장

    @Test
    void 평소에_원하는_대화_방식을_말하면_기억한다() {
        // when
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    @Test
    void 선호는_암호화해서_저장한다() {
        // when
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // then
        List<String> encryptedValues = ADMIN.sql("select encrypted_value from public.conversation_preferences where user_id = :u")
                .param("u", userId).query(String.class).list();
        assertThat(encryptedValues).hasSize(1);
        assertThat(encryptedValues.getFirst()).doesNotContain("listen");
    }

    @Test
    void 직접_말한_설정의_날짜는_DB에_무한_과거로_저장한다() {
        // when
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // then
        String bucket = ADMIN.sql("select bucket::text from public.conversation_preferences where user_id = :u")
                .param("u", userId).query(String.class).single();
        assertThat(bucket).isEqualTo("-infinity");
    }

    @Test
    void 선호가_바뀌면_대화_맥락의_버전을_한_번_올린다() {
        // when: 말 하나에 선호가 둘 있다
        say(LISTEN_FIRST + " 앞으론 먼저 추천해 줘.", AN_HOUR_AGO);

        // then
        assertThat(contextRevision()).isEqualTo(1);
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST, PreferenceValue.WELCOME));
    }

    @Test
    void 선호가_없는_대화는_맥락의_버전을_바꾸지_않는다() {
        // when
        say("오늘 산책했어", AN_HOUR_AGO);

        // then
        assertThat(countRows("conversation_preferences")).isZero();
        assertThat(countRows("chat_context_state")).isZero();
    }

    @Test
    void AI가_한_말에서는_배우지_않는다() {
        // when
        save(UUID.randomUUID(), message(UUID.randomUUID(), "assistant", LISTEN_FIRST, AN_HOUR_AGO));

        // then
        assertThat(findSaved()).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 같은_대화를_다시_보내도_선호는_그대로다() {
        // given
        UUID batchId = UUID.randomUUID();
        String message = message(UUID.randomUUID(), "user", LISTEN_FIRST, AN_HOUR_AGO);
        save(batchId, message);

        // when
        save(batchId, message);

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
        assertThat(contextRevision()).isEqualTo(1);
    }

    @Test
    void 선호_저장_전에_이미_저장된_대화를_다시_보내면_그때_배운다() {
        // given
        UUID batchId = UUID.randomUUID();
        String message = message(UUID.randomUUID(), "user", LISTEN_FIRST, AN_HOUR_AGO);
        save(batchId, message);
        ADMIN.sql("delete from public.conversation_preferences where user_id = :u").param("u", userId).update();

        // when
        save(batchId, message);

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    @Test
    void 나중에_한_말로_바뀐다() {
        // given
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // when
        say(ADVICE_WELCOME, AN_HOUR_AGO.plusSeconds(60));

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.ADVICE_WELCOME));
    }

    @Test
    void 먼저_한_말이_늦게_도착해도_나중에_한_말이_남는다() {
        // given
        say(ADVICE_WELCOME, AN_HOUR_AGO);

        // when
        say(LISTEN_FIRST, AN_HOUR_AGO.minusSeconds(60));

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.ADVICE_WELCOME));
        assertThat(contextRevision()).isEqualTo(1);
    }

    @Test
    void 잊어_달라고_하면_그_선호를_쓰지_않는다() {
        // given
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // when
        say(FORGET_SUPPORT, AN_HOUR_AGO.plusSeconds(60));

        // then
        assertThat(findSaved()).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 지운_기억의_대화가_다시_와도_배우지_않는다() {
        // given
        UUID batchId = UUID.randomUUID();
        insertMemoryOfBatch(batchId, "deleted");

        // when
        save(batchId, message(UUID.randomUUID(), "user", LISTEN_FIRST, AN_HOUR_AGO));

        // then
        assertThat(countRows("conversation_preferences")).isZero();
    }

    @Test
    void 동의를_철회했다가_다시_동의하면_그전에_한_말에서는_배우지_않는다() {
        // given: 다시 동의한 시각은 NOW
        delete("/api/memory-consent");
        post("/api/memory-consent",
                "{\"version\":\"" + CONSENT_VERSION + "\",\"privacy\":true,\"sensitive\":true}");

        // when
        say(LISTEN_FIRST, AN_HOUR_AGO);
        say(ADVICE_WELCOME, NOW);

        // then
        assertThat(countRows("conversation_preferences")).isEqualTo(1);
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.ADVICE_WELCOME));
    }

    // ── 반응에서 배우기

    @Test
    void 다른_날_두_번_같은_반응이면_선호로_본다() {
        // given
        say(LIKED_ADVICE, NOW.minus(DAY));
        LearnedPreferences afterFirstDay = findSaved();

        // when
        say(LIKED_ADVICE, AN_HOUR_AGO);

        // then
        assertThat(afterFirstDay).isEqualTo(LearnedPreferences.empty());
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.ADVICE_WELCOME));
    }

    @Test
    void 같은_날_두_번_반응한_것은_한_번으로_본다() {
        // when
        say(LIKED_ADVICE, AN_HOUR_AGO);
        say(LIKED_ADVICE, AN_HOUR_AGO.plusSeconds(60));

        // then
        assertThat(findSaved()).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 최근_두_번의_반응이_다르면_선호로_보지_않는다() {
        // when
        say(LIKED_ADVICE, NOW.minus(DAY.multipliedBy(2)));
        say(LIKED_ADVICE, NOW.minus(DAY));
        say(LIKED_LISTENING, AN_HOUR_AGO);

        // then
        assertThat(findSaved()).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 반응은_오늘을_포함해_30일_동안만_본다() {
        // given
        insertFeedback(PreferenceValue.LISTEN_FIRST, "2026-12-16");
        insertFeedback(PreferenceValue.LISTEN_FIRST, "2026-11-16");
        LearnedPreferences withExpiredFeedback = findSaved();

        // when
        insertFeedback(PreferenceValue.LISTEN_FIRST, "2026-11-17");

        // then
        assertThat(withExpiredFeedback).isEqualTo(LearnedPreferences.empty());
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    @Test
    void 직접_말한_설정은_그전의_반응을_지운다() {
        // given
        say(LIKED_ADVICE, NOW.minus(DAY.multipliedBy(2)));
        say(LIKED_ADVICE, NOW.minus(DAY));

        // when
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // then
        assertThat(countRows("conversation_preferences")).isEqualTo(1);
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    @Test
    void 잊어_달라고_한_뒤의_반응에서는_다시_배운다() {
        // given
        say(FORGET_SUPPORT, NOW.minus(DAY.multipliedBy(3)));

        // when
        say(LIKED_ADVICE, NOW.minus(DAY));
        say(LIKED_ADVICE, AN_HOUR_AGO);

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.ADVICE_WELCOME));
    }

    // ── 아직 저장되지 않은 말

    @Test
    void 아직_저장되지_않은_말의_선호도_바로_지킨다() {
        // given
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // when
        LearnedPreferences found = findWith(pending(ADVICE_WELCOME, NOW));

        // then
        assertThat(found).isEqualTo(preferences(PreferenceValue.ADVICE_WELCOME));
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    @Test
    void 방금_잊어_달라고_하면_저장된_선호도_쓰지_않는다() {
        // given
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // when
        LearnedPreferences found = findWith(pending(FORGET_SUPPORT, NOW));

        // then
        assertThat(found).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 저장된_설정보다_먼저_한_말은_쓰지_않는다() {
        // given
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // when
        LearnedPreferences found = findWith(pending(ADVICE_WELCOME, AN_HOUR_AGO.minusSeconds(1)));

        // then
        assertThat(found).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    @Test
    void 이미_저장된_말이면_다시_반영하지_않는다() {
        // given: 저장된 뒤 다른 말로 바뀌었다
        UUID messageId = UUID.randomUUID();
        save(UUID.randomUUID(), message(messageId, "user", "오늘 산책했어", AN_HOUR_AGO));

        // when
        LearnedPreferences found = findWith(PendingTurnRequest.of(messageId, LISTEN_FIRST, NOW));

        // then
        assertThat(found).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 미래이거나_30일이_지난_말은_쓰지_않는다() {
        // when
        LearnedPreferences future = findWith(pending(LISTEN_FIRST, NOW.plus(Duration.ofMinutes(6))));
        LearnedPreferences expired = findWith(pending(LISTEN_FIRST, NOW.minus(DAY.multipliedBy(30))));

        // then
        assertThat(future).isEqualTo(LearnedPreferences.empty());
        assertThat(expired).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 동의하지_않은_회원의_말은_쓰지_않는다() {
        // when
        LearnedPreferences found =
                learnedPreferenceService.findPreferences(otherUserId, List.of(pending(LISTEN_FIRST, NOW)));

        // then
        assertThat(found).isEqualTo(LearnedPreferences.empty());
    }

    // ── 회원 분리와 지우기

    @Test
    void 다른_회원의_선호는_보이지_않는다() {
        // given
        insertConsent(otherUserId, CONSENT_VERSION);

        // when
        say(LISTEN_FIRST, AN_HOUR_AGO);

        // then
        LearnedPreferences found = learnedPreferenceService.findPreferences(otherUserId, List.of());
        assertThat(found).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 풀리지_않는_선호는_쓰지_않고_다른_선호는_그대로_쓴다() {
        // given
        say(LISTEN_FIRST + " 앞으론 먼저 추천해 줘.", AN_HOUR_AGO);
        ADMIN.sql("""
                update public.conversation_preferences set encrypted_value = repeat('A', 60)
                where user_id = :u and preference = 'support'""").param("u", userId).update();

        // when
        LearnedPreferences found = findSaved();

        // then
        assertThat(found).isEqualTo(preferences(PreferenceValue.WELCOME));
    }

    @Test
    void 기억을_지우면_그_대화에서_배운_선호도_지우고_다시_배우지_않는다() {
        // given
        UUID batchId = UUID.randomUUID();
        String message = message(UUID.randomUUID(), "user", LISTEN_FIRST, AN_HOUR_AGO);
        save(batchId, message);
        UUID memoryId = insertReadyMemory(userId, "들어 주기를 바란다", NOW);
        linkToBatch(memoryId, batchId);

        // when
        delete("/api/memories/" + memoryId);
        save(batchId, message);

        // then
        assertThat(countValues()).isZero();
        assertThat(findSaved()).isEqualTo(LearnedPreferences.empty());
    }

    @Test
    void 기억을_지우면_함께_합쳐진_다른_대화에서_배운_선호도_지운다() {
        // given: 두 대화의 기억이 하나로 합쳐졌다
        UUID batchId = UUID.randomUUID();
        save(batchId, message(UUID.randomUUID(), "user", LISTEN_FIRST, AN_HOUR_AGO));
        UUID siblingId = insertMemoryOfBatch(batchId, "deleted");
        UUID requestedId = insertMemory(userId, "deleted", NOW);
        UUID mergedId = insertReadyMemory(userId, "합친 기억", NOW);
        insertMergeSource(siblingId, mergedId);
        insertMergeSource(requestedId, mergedId);

        // when
        delete("/api/memories/" + requestedId);

        // then
        assertThat(countValues()).isZero();
    }

    @Test
    void 상관없는_기억을_지우면_선호는_남는다() {
        // given
        say(LISTEN_FIRST, AN_HOUR_AGO);
        UUID memoryId = insertReadyMemory(userId, "산책을 좋아한다", NOW);

        // when
        delete("/api/memories/" + memoryId);

        // then
        assertThat(findSaved()).isEqualTo(preferences(PreferenceValue.LISTEN_FIRST));
    }

    // ── 도우미

    private void say(String content, Instant spokenAt) {
        save(UUID.randomUUID(), message(UUID.randomUUID(), "user", content, spokenAt));
    }

    private void save(UUID batchId, String message) {
        String body = "{\"id\":\"" + batchId + "\",\"messages\":[" + message + "]}";
        HttpResponse<String> response = post("/api/conversations", body);
        assertThat(response.statusCode()).isEqualTo(200);
    }

    private static String message(UUID id, String role, String content, Instant spokenAt) {
        return "{\"id\":\"" + id + "\",\"role\":\"" + role + "\",\"content\":\"" + content + "\",\"at\":"
                + spokenAt.toEpochMilli() + "}";
    }

    private static PendingTurnRequest pending(String content, Instant spokenAt) {
        return PendingTurnRequest.of(UUID.randomUUID(), content, spokenAt);
    }

    private LearnedPreferences findSaved() {
        return learnedPreferenceService.findPreferences(userId, List.of());
    }

    private LearnedPreferences findWith(PendingTurnRequest pendingTurn) {
        return learnedPreferenceService.findPreferences(userId, List.of(pendingTurn));
    }

    private static LearnedPreferences preferences(PreferenceValue... preferenceValues) {
        return LearnedPreferences.of(List.of(preferenceValues));
    }

    private void insertFeedback(PreferenceValue preferenceValue, String day) {
        UUID messageId = insertMessage(userId, "user", "예전 반응", AN_HOUR_AGO);
        PreferenceKey preferenceKey = preferenceValue.getKey();
        String payload = "{\"" + preferenceKey.getCode() + "\":\"" + preferenceValue.getCode() + "\"}";
        EncryptedField encrypted =
                cipherOf(userId).encryptPreference(preferenceKey, PreferenceKind.FEEDBACK, messageId, payload);
        ADMIN.sql("""
                insert into public.conversation_preferences
                  (user_id, preference, bucket, source_id, source_batch, source_at, encrypted_value, key_version)
                values (:u, :p, cast(:day as date), :source, gen_random_uuid(), :at, :value, :version)""")
                .param("u", userId).param("p", preferenceKey.getCode()).param("day", day).param("source", messageId)
                .param("at", Timestamp.from(AN_HOUR_AGO)).param("value", encrypted.getValue())
                .param("version", encrypted.getKeyVersion()).update();
    }

    private UUID insertMemoryOfBatch(UUID batchId, String status) {
        UUID memoryId = insertMemory(userId, status, NOW);
        linkToBatch(memoryId, batchId);
        return memoryId;
    }

    /** 기억을 이 묶음에서 나온 것으로 만든다 */
    private void linkToBatch(UUID memoryId, UUID batchId) {
        ADMIN.sql("update public.conversation_memories set source_key = :key where id = :id")
                .param("key", ConversationMemory.sourceKeyOfBatch(batchId)).param("id", memoryId).update();
    }

    private void insertMergeSource(UUID source, UUID target) {
        ADMIN.sql("insert into public.memory_merge_sources (source_id, target_id) values (:s, :t)")
                .param("s", source).param("t", target).update();
    }

    private int contextRevision() {
        return ADMIN.sql("select revision from public.chat_context_state where user_id = :u")
                .param("u", userId).query(Integer.class).single();
    }

    private int countValues() {
        return ADMIN.sql("select count(encrypted_value) from public.conversation_preferences where user_id = :u")
                .param("u", userId).query(Integer.class).single();
    }

    private int countRows(String table) {
        return ADMIN.sql("select count(*) from public." + table + " where user_id = :u")
                .param("u", userId).query(Integer.class).single();
    }
}
