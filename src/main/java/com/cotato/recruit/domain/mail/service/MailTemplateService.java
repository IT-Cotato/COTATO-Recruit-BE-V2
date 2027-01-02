package com.cotato.recruit.domain.mail.service;

import com.cotato.recruit.domain.mail.entity.MailTemplate;
import com.cotato.recruit.domain.mail.entity.MailTemplateContent;
import com.cotato.recruit.domain.mail.repository.MailTemplateRepository;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MailTemplateService {

    private final MailTemplateRepository templates;

    public Page<MailTemplate> list(Member actor, int page, int size) {
        actor.requireOperator();
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "페이지는 0부터, 크기는 1~100까지 지정하세요.");
        }
        return templates.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }

    public MailTemplate detail(Member actor, long id) {
        actor.requireOperator();
        return find(id);
    }

    @Transactional
    public MailTemplate create(Member actor, MailTemplateContent content) {
        actor.requireOperator();
        return templates.save(MailTemplate.create(content, actor.getId()));
    }

    @Transactional
    public MailTemplate update(Member actor, long id, Long version, MailTemplateContent content) {
        actor.requireOperator();
        if (version == null || version < 0) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "상세 조회에서 받은 version이 필요합니다.");
        }
        var template = lock(id);
        if (!template.getVersion().equals(version)) {
            throw new RecruitException(ErrorCode.MAIL_TEMPLATE_CONFLICT);
        }
        template.update(content, actor.getId());
        templates.flush();
        return template;
    }

    @Transactional
    public MailTemplate duplicate(Member actor, long id) {
        actor.requireOperator();
        return templates.save(find(id).duplicate(actor.getId()));
    }

    @Transactional
    public void delete(Member actor, long id) {
        actor.requireOperator();
        templates.delete(lock(id));
    }

    private MailTemplate find(long id) {
        checkId(id);
        return templates.findById(id).orElseThrow(() -> new RecruitException(ErrorCode.MAIL_TEMPLATE_NOT_FOUND));
    }

    private MailTemplate lock(long id) {
        checkId(id);
        return templates.findByIdForUpdate(id)
                .orElseThrow(() -> new RecruitException(ErrorCode.MAIL_TEMPLATE_NOT_FOUND));
    }

    private void checkId(long id) {
        if (id < 1) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "템플릿 ID는 1 이상이어야 합니다.");
        }
    }
}
