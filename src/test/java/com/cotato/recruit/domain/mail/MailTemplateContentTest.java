package com.cotato.recruit.domain.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.domain.mail.entity.MailTemplate;
import com.cotato.recruit.domain.mail.entity.MailTemplateContent;
import com.cotato.recruit.global.exception.RecruitException;
import org.junit.jupiter.api.Test;

class MailTemplateContentTest {

    @Test
    void preservesSupportedFormattingAndHttpsReferences() {
        var content = template("""
                <h2>안내</h2><p><u>중요</u><strong>내용</strong></p><ul><li>일정</li></ul>
                <a href="https://example.test/notice">확인하기</a>
                <img src="https://example.test/notice.png" alt="안내 그림">
                """);

        assertThat(content.body()).contains("<h2>안내</h2>", "<u>중요</u>", "<strong>내용</strong>",
                "<ul><li>일정</li></ul>", "href=\"https://example.test/notice\"", "src=\"https://example.test/notice.png\"");
    }

    @Test
    void removesExternalStylesUnsupportedElementsAndNonHttpsReferences() {
        var content = template("""
                <p style="color:red">본문</p><a href="/relative">사이트</a>
                <img src="http://example.test/notice.png"><video controls></video>
                """);

        assertThat(content.body()).contains("<p>본문</p>", "사이트")
                .doesNotContain("style=", "href=", "src=", "<video");
    }

    @Test
    void rejectsAnEmptyHtmlFragmentAndMultilineSubject() {
        assertThatThrownBy(() -> template("<p>&nbsp;<br></p>"))
                .isInstanceOf(RecruitException.class).hasMessage("메일 본문을 입력해 주세요.");
        assertThatThrownBy(() -> new MailTemplateContent("템플릿", "코테이토", "첫 줄\n다음 줄", "<p>본문</p>"))
                .isInstanceOf(RecruitException.class);
    }

    @Test
    void duplicationFitsTheNameLimitWithoutSplittingASupplementaryCharacter() {
        var name = "가".repeat(96) + "\uD83D\uDE03" + "나다";
        var original = MailTemplate.create(new MailTemplateContent(name, "코테이토", "제목", "<p>본문</p>"), 1);

        var copied = original.duplicate(2);

        assertThat(original.getName()).isEqualTo(name);
        assertThat(copied.getName()).isEqualTo("가".repeat(96) + " 사본");
        assertThat(copied.getUpdatedBy()).isEqualTo(2L);
        assertThat(copied.getBody()).isEqualTo(original.getBody());
    }

    private MailTemplateContent template(String body) {
        return new MailTemplateContent("템플릿", "코테이토", "제목", body);
    }
}
