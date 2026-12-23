package ur.here.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 자주 한 말 세기. 예문은 이관 전 테스트(src/lib/report.test.ts)와 같다.
 */
class WordCounterTest {

    @Test
    void 조사와_서술어를_떼고_이름씨만_센다() {
        // given
        List<String> texts = List.of(
                "오늘 회의에서 내 기획안이 또 밀렸어. 팀장님이 다음 주에 따로 얘기하자는데 벌써 신경 쓰여.",
                "기획안을 고쳐야 할지 모르겠어. 주말에 산책했어. 고양이가 귀여웠고 바나나를 먹었어.",
                "친구하고 영어 공부하는 중이야. 우울하고 불안했어. 공황 같아. 010-1234-5678 abc 2026",
                "몽글이가 회의 전에 정리하면 좋대. 약을 먹어야 하나 병원 진단");

        // when
        Map<String, Integer> words = WordCounter.count(texts, List.of("몽글이"));

        // then
        assertThat(words).containsEntry("회의", 2).containsEntry("기획안", 2)
                .containsKeys("팀장님", "주말", "산책", "고양이", "바나나", "친구", "영어", "공부")
                .doesNotContainKeys("회의에서", "기획안이", "밀렸어", "쓰여", "할지", "모르겠어", "산책했어", "귀여웠고", "먹었어",
                        "오늘", "따로", "벌써");
    }

    @Test
    void 마음_상태와_의료_표현은_자주_한_말로_세지_않는다() {
        // given
        List<String> texts = List.of("우울하고 불안했어. 공황 같아.", "약을 먹어야 하나 병원 진단");

        // when
        Map<String, Integer> words = WordCounter.count(texts, List.of());

        // then
        assertThat(words).doesNotContainKeys("우울", "불안", "공황", "병원", "진단");
    }

    @Test
    void 회원과_캐릭터_이름은_조사가_붙어도_세지_않는다() {
        // given
        List<String> texts = List.of("나비가 산책", "나비 산책");

        // when
        Map<String, Integer> words = WordCounter.count(texts, List.of("나비"));

        // then
        assertThat(words).containsOnly(Map.entry("산책", 2));
    }

    @Test
    void 많이_나온_순서로_20개까지_남긴다() {
        // given
        String manyWords = "사과 포도 수박 참외 딸기 감자 고구마 당근 양파 마늘 상추 시금치 호박 가지 버섯 두부 김치 라면 국수 만두 떡국";

        // when
        Map<String, Integer> words = WordCounter.count(List.of(manyWords, "떡국 떡국"), List.of());

        // then
        assertThat(words).hasSize(20).containsEntry("떡국", 3);
        assertThat(words.keySet().iterator().next()).isEqualTo("떡국");
    }

    @ParameterizedTest
    @CsvSource({
            "기획안이, 기획안", "친구가, 친구", "회의, 회의", "고양이, 고양이", "바나나, 바나나", "가을, 가을",
            "잠을, ''", "주에, ''", "회의에서, 회의"
    })
    void 한_글자_조사는_받침이_맞을_때만_뗀다(String token, String expected) {
        // when
        String word = KoreanWord.stripParticle(token);

        // then
        assertThat(word).isEqualTo(expected);
    }
}
