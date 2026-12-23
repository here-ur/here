package ur.here.report.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import ur.here.common.safety.CrisisSignal;

/**
 * 자주 한 말 세기. 한글 단어만 세고, 하루에 많이 나온 순으로 20개까지 남긴다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class WordCounter {

    private static final int MAX_DAY_WORDS = 20;
    private static final Pattern KOREAN_TOKEN = Pattern.compile("[가-힣]+");

    /** 많이 나온 순(같으면 먼저 나온 순). 위기 표현이 있는 말은 통째로 뺀다 */
    static Map<String, Integer> count(List<String> texts, List<String> excludedNames) {
        Set<String> skippedWords = findSkippedWords(excludedNames);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String text : texts) {
            if (CrisisSignal.isIn(text)) {
                continue;
            }
            String normalizedText = Normalizer.normalize(text, Normalizer.Form.NFC);
            Matcher tokenMatcher = KOREAN_TOKEN.matcher(normalizedText);
            while (tokenMatcher.find()) {
                String token = tokenMatcher.group();
                String word = KoreanWord.extract(token);
                if (!word.isEmpty() && !skippedWords.contains(word) && !skippedWords.contains(token)) {
                    counts.merge(word, 1, Integer::sum);
                }
            }
        }
        return keepMostFrequent(counts);
    }

    /** 이름과 조사를 뗀 이름 */
    private static Set<String> findSkippedWords(List<String> excludedNames) {
        Set<String> skippedWords = new HashSet<>();
        for (String name : excludedNames) {
            skippedWords.add(name);
            skippedWords.add(KoreanWord.stripParticle(name));
        }
        return skippedWords;
    }

    private static Map<String, Integer> keepMostFrequent(Map<String, Integer> counts) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
        Map<String, Integer> mostFrequent = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : entries.subList(0, Math.min(MAX_DAY_WORDS, entries.size()))) {
            mostFrequent.put(entry.getKey(), entry.getValue());
        }
        return mostFrequent;
    }
}
