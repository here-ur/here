package ur.here.home.domain;

import java.util.regex.Pattern;

/**
 * 홈 인사에 쓰지 않을 내용을 거른다: 민감한 이야기, 싫어하거나 그만둔 것.
 * AI에 보내기 전의 넉넉한 거름망이며, 민감한 표현을 모두 찾아낸다는 보장은 아니다.
 */
final class GreetingTopicFilter {

    private static final Pattern PRIVATE_TOPIC = Pattern.compile(
            "건강|병원|진단|치료|약물|복용|정신|우울|불안|자해|자살|트라우마|폭력|학대|성적|성생활|임신|유산|장애|알레르기|이혼|사별|부채|빚|급여|연봉|계좌|비밀번호|인증번호|"
            + "전화번호|주소|정치|종교|의료|질병|질환|통증|수술|중독|공황|암\\b|HIV|ADHD|PTSD|depress|anxiety|diagnos|medic|suicid|"
            + "trauma|pregnan|religio|politic|password|salary|debt|https?:|@|\\d{3}[- ]?\\d{3,4}",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NEGATIVE = Pattern.compile(
            "싫어|싫다|그만|더 이상|안 좋아|좋아하지|끊었|잊어|삭제|철회|no longer|dislike|hate|forget|delete",
            Pattern.CASE_INSENSITIVE);

    private GreetingTopicFilter() {
    }

    static boolean isPrivate(String text) {
        return PRIVATE_TOPIC.matcher(text).find();
    }

    static boolean isNegative(String text) {
        return NEGATIVE.matcher(text).find();
    }
}
