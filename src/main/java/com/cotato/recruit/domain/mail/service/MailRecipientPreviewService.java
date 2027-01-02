package com.cotato.recruit.domain.mail.service;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MailRecipientPreviewService {

    private final Validator validator;

    public Result preview(Member actor, List<String> directEmails, List<String> excludedEmails) {
        actor.requireOperator();
        var excluded = new HashSet<String>();
        for (String input : excludedEmails) {
            String email = validEmail(input);
            if (email == null) {
                throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "제외 목록의 이메일 형식을 확인해 주세요.");
            }
            excluded.add(key(email));
        }

        var addresses = new LinkedHashMap<String, String>();
        var invalidIndices = new ArrayList<Integer>();
        int duplicates = 0;
        for (int i = 0; i < directEmails.size(); i++) {
            String email = validEmail(directEmails.get(i));
            if (email == null) {
                invalidIndices.add(i);
            } else if (addresses.putIfAbsent(key(email), email) != null) {
                duplicates++;
            }
        }

        int beforeExclusion = addresses.size();
        addresses.keySet().removeAll(excluded);
        return new Result(List.copyOf(addresses.values()), duplicates, beforeExclusion - addresses.size(),
                List.copyOf(invalidIndices));
    }

    private String validEmail(String input) {
        if (input == null) {
            return null;
        }
        String email = input.strip();
        return email.isEmpty() || email.codePoints().anyMatch(Character::isISOControl)
                || !validator.validate(new Address(email)).isEmpty() ? null : email;
    }

    private String key(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    private record Address(@Email String value) {}

    public record Result(List<String> recipients, int duplicateCount, int excludedCount, List<Integer> invalidIndices) {}
}
