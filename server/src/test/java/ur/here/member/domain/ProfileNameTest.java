package ur.here.member.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProfileNameTest {

    @ParameterizedTest
    @CsvSource({"나비, 나비", "' 나비  고양이 ', 나비 고양이", "abc-123, abc123", "가나다라마바사아자차카, 가나다라마바사아자차"})
    void 캐릭터_이름은_한글_영문_숫자_열_글자까지_쓴다(String name, String expected) {
        // when
        String companionName = ProfileName.cleanCompanion(name);

        // then
        assertThat(companionName).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "😀", "!!"})
    void 캐릭터_이름에_쓸_글자가_없으면_기본_이름을_쓴다(String name) {
        // when
        String companionName = ProfileName.cleanCompanion(name);

        // then
        assertThat(companionName).isEqualTo("호야");
    }

    @ParameterizedTest
    @CsvSource({"' 김  민 ', 김 민", "✨별✨, 별", "नमस्ते, नमस्ते", "가나다라마바사아자차카타파, 가나다라마바사아자차카타"})
    void 회원_이름은_글자와_숫자만_열두_글자까지_쓴다(String name, String expected) {
        // when
        String nickname = ProfileName.cleanNickname(name);

        // then
        assertThat(nickname).isEqualTo(expected);
    }

    @Test
    void 회원_이름에서_보이지_않는_글자를_뺀다() {
        // when
        String nickname = ProfileName.cleanNickname("민​수﻿");

        // then
        assertThat(nickname).isEqualTo("민수");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "✨", "ㅤ"})
    void 회원_이름에_쓸_글자가_없으면_이름이_없는_것으로_본다(String name) {
        // when
        String nickname = ProfileName.cleanNickname(name);

        // then
        assertThat(nickname).isEmpty();
    }
}
