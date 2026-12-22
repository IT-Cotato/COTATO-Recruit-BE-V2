package com.cotato.recruit.domain.member.service;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberStatus;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberLoginService {

    private final MemberRepository memberRepository;
    private final Clock clock;

    @Transactional
    public Member login(GoogleProfile profile) {
        memberRepository.upsertGoogleMember(profile.subject(), profile.email(), profile.displayName(),
                LocalDateTime.now(clock));
        Member member = memberRepository.findByGoogleSub(profile.subject()).orElseThrow();
        return requireActive(member);
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public Member currentMember(long memberId) {
        return requireActive(memberRepository.findById(memberId)
                .orElseThrow(() -> new RecruitException(ErrorCode.AUTH_LOGIN_REQUIRED)));
    }

    private Member requireActive(Member member) {
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new RecruitException(ErrorCode.AUTH_ACCOUNT_BLOCKED);
        }
        return member;
    }
}
