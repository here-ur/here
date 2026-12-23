package ur.here.report.domain;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.common.safety.ClinicalWords;
import ur.here.common.safety.CrisisSignal;

/**
 * 띄어쓰기로 나눈 한글 토막에서 이름씨만 남긴다. 규칙은 Next의 lib/report.ts와 같다(바꾸면 저장된 숫자와 어긋남).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class KoreanWord {

    private static final int MIN_LENGTH = 2;
    private static final int MAX_LENGTH = 10;

    /** 자주 쓰지만 이야깃거리가 아닌 말 */
    private static final Set<String> STOPWORDS = Set.of("""
            나 너 저 내 제 우리 저희 나는 내가 너는 네가 저는 제가 나도 너도 나를 너를 날 그냥 진짜 정말 너무 아주 완전 좀 많이
            조금 약간 되게 엄청 별로 그래도 그나마 오늘 어제 내일 지금 이제 아까 요즘 요새 매일 항상 맨날 가끔 자주 계속 다시 또
            막 근데 그런데 그래서 그리고 그러니까 그러면 그럼 그래 그치 하지만 아니면 그거 이거 저거 그게 이게 저게 그건 이건 거기
            여기 저기 그때 이때 뭐 뭔가 뭔지 뭐가 뭘 어떻게 어떡해 왜 언제 어디 누구 무슨 어떤 이런 저런 그런 이렇게 그렇게 저렇게
            같이 혼자 함께 모두 다들 전부 하나 따로 벌써 먼저 다음 이미 아직 일단 혹시 바로 빨리 천천히 갑자기 드디어 결국 원래
            사실 제일 가장 더 덜 꼭 절대 아마 대충 있어 없어 있는 없는 있고 없고 있다 없다 했어 해서 하는 하고 해요 했어요 하면
            했는데 좋아 싫어 몰라 아니 아니야 아냐 응 웅 네 예 음 흠 아 어 오 와 헐 ㅋㅋ 생각 느낌 기분 마음 정도 때문 때문에
            거 것 수 게 건 걸 데 줄 듯 몽글이 호야
            """.strip().split("\\s+"));

    /** 두 글자 이상 조사. 앞에서부터 맞춰 보므로 긴 것이 먼저다 */
    private static final List<String> LONG_PARTICLES = List.of(
            "에서는", "에게는", "으로는", "이라고", "이라는", "한테서", "에게서", "까지는", "부터는", "에서도", "이랑은", "에서",
            "에게", "한테", "까지", "부터", "처럼", "보다", "으로", "이랑", "라고", "라는", "하고", "이나", "에는", "에도",
            "께서", "만큼", "밖에");

    /** 한 글자 조사: 받침 뒤, 받침 없는 글자 뒤, 어디든 붙는 것 */
    private static final String PARTICLES_AFTER_FINAL = "은이을과";
    private static final String PARTICLES_AFTER_OPEN = "는가를와랑";
    private static final String PARTICLES_ANYWHERE = "에도만의로";

    /** 조사처럼 끝나지만 원래 단어인 말 */
    private static final Set<String> KEPT_WORDS = Set.of(
            "고양이", "바나나", "어머니", "할머니", "아버지", "오이", "사이", "나이", "아이", "가을", "마을", "하늘", "구름",
            "바다");

    /** '산책했어', '공부하는'처럼 하다가 붙은 말의 뒷부분 */
    private static final Pattern HA_SUFFIX = Pattern.compile(
            "(했어요|했는데|하면서|하니까|하는데|했던|하던|했어|했다|했고|해서|하는|하고|하면|해요|한다|할래|할까|하기|해야|하자|해도)$");

    /** 동사·형용사 끝맺음 */
    private static final Pattern ENDINGS = Pattern.compile(
            "(했어|했다|했는|해서|하는|한데|는데|은데|인데|싶어|싶다|싶은|같아|같은|같다|거든|잖아|니까|어서|아서|었어|았어|겠어|면서|"
            + "지만|네요|어요|아요|해요|습니다|니다|는지|을까|할까|려고|으면|하다|한다|된다|됐어|되는|있다|없다|있어|없어|있는|없는|었다|"
            + "았다|였다|이야|거야|는거|던데|더라|래요|대요|해줘|줄래)$");

    /** '밀렸어', '고쳐야'처럼 활용된 말 */
    private static final Pattern CONJUGATED = Pattern.compile(
            "(야지|어야|아야|여야|해야|려야|쳐야|워야|와야|봐야|져야|겨야|줘야|돼야|써야|쓰여|여서|워서|겨서|려서|쳐서|고서)$");

    /** 자주 한 말로 내보이지 않는 마음 상태 표현 */
    private static final Pattern SENSITIVE = Pattern.compile("우울|불안|공황|죽|자살|자해|살기|사라지|외로|무기력|불면|트라우마");

    private static final char FIRST_SYLLABLE = '가';
    private static final char LAST_SYLLABLE = '힣';
    private static final int FINALS_PER_VOWEL = 28;
    private static final int FINAL_RIEUL = 8;
    private static final int FINAL_SSANG_SIOT = 20;

    /** 토막에서 셀 말을 뽑는다. 셀 말이 없으면 빈 문자열 */
    static String extract(String token) {
        if (STOPWORDS.contains(token)) {
            return "";
        }
        String word = findStem(token);
        return isCountable(word) ? word : "";
    }

    private static String findStem(String token) {
        Matcher haSuffix = HA_SUFFIX.matcher(token);
        if (haSuffix.find() && haSuffix.start() >= MIN_LENGTH) {
            return token.substring(0, haSuffix.start());
        }
        if (isPredicate(token) || ENDINGS.matcher(token).find()) {
            return "";
        }
        return stripParticle(token);
    }

    private static boolean isCountable(String word) {
        if (word.length() < MIN_LENGTH || word.length() > MAX_LENGTH || STOPWORDS.contains(word)) {
            return false;
        }
        boolean predicate = ENDINGS.matcher(word).find();
        boolean sensitive = SENSITIVE.matcher(word).find() || ClinicalWords.isIn(word) || CrisisSignal.isIn(word);
        return !predicate && !sensitive;
    }

    /** ㅆ 받침(했, 있, 었)이 있거나 ㄹ 받침 뒤에 지·게·래·까가 오면 동사·형용사로 본다 */
    private static boolean isPredicate(String token) {
        boolean hasSsangSiot = token.chars().anyMatch(syllable -> finalIndexOf((char) syllable) == FINAL_SSANG_SIOT);
        if (hasSsangSiot || CONJUGATED.matcher(token).find()) {
            return true;
        }
        if (token.length() < 2) {
            return false;
        }
        char last = token.charAt(token.length() - 1);
        char previous = token.charAt(token.length() - 2);
        return "지게래까".indexOf(last) >= 0 && finalIndexOf(previous) == FINAL_RIEUL;
    }

    /** 단어 끝 조사를 하나 뗀다. 남는 말이 한 글자면 원래 말을 알 수 없어 빈 문자열을 돌려준다 */
    static String stripParticle(String token) {
        if (KEPT_WORDS.contains(token)) {
            return token;
        }
        for (String particle : LONG_PARTICLES) {
            boolean stemLongEnough = token.length() - particle.length() >= MIN_LENGTH;
            if (stemLongEnough && token.endsWith(particle)) {
                return token.substring(0, token.length() - particle.length());
            }
        }
        return stripShortParticle(token);
    }

    private static String stripShortParticle(String token) {
        if (token.length() < 2) {
            return token;
        }
        String stem = token.substring(0, token.length() - 1);
        char last = token.charAt(token.length() - 1);
        char previous = stem.charAt(stem.length() - 1);
        boolean stemLongEnough = stem.length() >= MIN_LENGTH;
        boolean hasFinal = finalIndexOf(previous) > 0;
        String matchingParticles = hasFinal ? PARTICLES_AFTER_FINAL : PARTICLES_AFTER_OPEN;
        if (matchingParticles.indexOf(last) >= 0) {
            return stemLongEnough ? stem : "";
        }
        if (PARTICLES_ANYWHERE.indexOf(last) >= 0 && stemLongEnough) {
            return stem;
        }
        // '주에'는 원래 말을 알 수 없다. '회의', '포도' 같은 말은 그대로 둔다
        return last == '에' ? "" : token;
    }

    /** 받침 번호(없으면 0, 한글이 아니면 -1) */
    private static int finalIndexOf(char syllable) {
        if (syllable < FIRST_SYLLABLE || syllable > LAST_SYLLABLE) {
            return -1;
        }
        return (syllable - FIRST_SYLLABLE) % FINALS_PER_VOWEL;
    }
}
