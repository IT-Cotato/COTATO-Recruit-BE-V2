package com.cotato.recruit.domain.mail.entity;

import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

public record MailTemplateContent(String name, String senderName, String subject, String body) {

    public static final int NAME_LIMIT = 100;
    public static final int SENDER_LIMIT = 50;
    public static final int SUBJECT_LIMIT = 80;
    public static final int BODY_LIMIT = 100_000;

    private static final Safelist MAIL_HTML = Safelist.none()
            .addTags("p", "br", "strong", "b", "em", "i", "u", "h1", "h2", "h3", "h4",
                    "ul", "ol", "li", "blockquote", "div", "span", "a", "img")
            .addAttributes("a", "href", "title")
            .addAttributes("img", "src", "alt", "width", "height")
            .addProtocols("a", "href", "https")
            .addProtocols("img", "src", "https")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer");

    public MailTemplateContent {
        name = line(name, NAME_LIMIT, "템플릿 이름");
        senderName = line(senderName, SENDER_LIMIT, "발신자 이름");
        subject = line(subject, SUBJECT_LIMIT, "메일 제목");
        if (body == null || body.length() > BODY_LIMIT) {
            throw badRequest("메일 본문은 100,000자 이내로 입력해 주세요.");
        }

        body = cleanHtml(body);
        var fragment = Jsoup.parseBodyFragment(body).body();
        if (fragment.text().isBlank() && fragment.selectFirst("img[src]") == null) {
            throw badRequest("메일 본문을 입력해 주세요.");
        }
        if (body.length() > BODY_LIMIT) {
            throw badRequest("정리한 메일 본문이 100,000자를 초과합니다.");
        }
    }

    public static String cleanHtml(String body) {
        return Jsoup.clean(body, "", MAIL_HTML, new Document.OutputSettings().prettyPrint(false));
    }

    private static String line(String value, int limit, String label) {
        if (value == null || value.isBlank() || value.length() > limit
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw badRequest(label + "은 한 줄로 " + limit + "자 이내여야 합니다.");
        }
        return value.strip();
    }

    private static RecruitException badRequest(String message) {
        return new RecruitException(ErrorCode.COMMON_BAD_REQUEST, message);
    }
}
