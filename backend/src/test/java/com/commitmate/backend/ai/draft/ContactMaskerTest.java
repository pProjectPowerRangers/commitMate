package com.commitmate.backend.ai.draft;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ContactMaskerTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "문의 010-1234-5678로, 문의 [전화번호]로",
            "문의 01012345678, 문의 [전화번호]",
            "문의 010 1234 5678, 문의 [전화번호]",
            "문의 +82 10-1234-5678, 문의 [전화번호]",
            "사무실 02-123-4567, 사무실 [전화번호]",
            "사무실 031)123-4567, 사무실 [전화번호]",
            "메일 a.b+c@gachon.ac.kr로, 메일 [이메일]로",
            "오픈채팅 https://open.kakao.com/o/abc123 들어오세요, 오픈채팅 [링크] 들어오세요",
            "오픈채팅 open.kakao.com/o/abc123, 오픈채팅 [링크]"
    })
    void masks(String text, String expected) {
        assertThat(ContactMasker.mask(text)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "모집 마감 2027-01-10, 활동 2027.01.11 ~ 2027.02.26",
            "1/11~2/26, 주 10시간, 백엔드 2명",
            "Node.js랑 Spring Boot 4.0.10을 써요"
    })
    void keepsDatesAndSkills(String text) {
        assertThat(ContactMasker.mask(text)).isEqualTo(text);
    }
}
