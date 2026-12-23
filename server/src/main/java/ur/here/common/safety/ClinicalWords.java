package ur.here.common.safety;

import java.util.List;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 병명·약·치료 같은 의료 표현. 약속·약간·예약처럼 일상에서 쓰는 말은 걸리지 않는다(Next의 clinical.ts와 같은 목록).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ClinicalWords {

    /** 자바스크립트처럼 유니코드 띄어쓰기도 띄어쓰기로 본다 */
    private static final int FLAGS = Pattern.UNICODE_CHARACTER_CLASS;

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("진단|처방|복용|투약|약물|알약|약국|수면\\s*유도제|수면제|진통제|안정제|항우울제|영양제|보충제|진료|입원|응급실|한의원", FLAGS),
            Pattern.compile("치료|병원|정신과|정신\\s*건강\\s*의학과|검사\\s*받", FLAGS),
            Pattern.compile("우울증|공황|불안\\s*장애|강박|조울|양극성|ADHD|PTSD|트라우마|섭식\\s*장애|불면증|질환|질병|증상|병명",
                    FLAGS | Pattern.CASE_INSENSITIVE),
            Pattern.compile("(^|[^가-힣])약(을|이|은|도|만|부터)?\\s*(먹|드시|드세|챙기|챙겨|복용|끊|줄이|늘리|바꾸)", FLAGS),
            Pattern.compile("(^|[^가-힣])약사", FLAGS),
            Pattern.compile("의사\\s*(선생님|한테|에게|와\\s|랑|상담)", FLAGS));

    /** 의료 표현이 들어 있는지 */
    public static boolean isIn(String text) {
        return PATTERNS.stream().anyMatch(pattern -> pattern.matcher(text).find());
    }
}
