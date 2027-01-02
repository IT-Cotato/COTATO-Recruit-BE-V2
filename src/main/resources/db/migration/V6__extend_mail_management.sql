ALTER TABLE mail_templates ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE mails
    ADD COLUMN from_address VARCHAR(320) NULL,
    ADD COLUMN idempotency_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN deleted_at DATETIME(6) NULL,
    ADD UNIQUE KEY uk_mails_sender_idempotency (sender_id, idempotency_key),
    DROP CHECK ck_mails_status,
    ADD CONSTRAINT ck_mails_status CHECK (status IN ('QUEUED', 'SCHEDULED', 'SENDING', 'SENT', 'CANCELED'));

-- 한 행은 의도적으로 발송하는 시도 한 번이다. 일시 장애 후 호출은 같은 행을 재사용한다.
CREATE TABLE mail_delivery_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    mail_recipient_id BIGINT NOT NULL,
    attempt_no INT NOT NULL,
    status VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NULL,
    first_attempt_at DATETIME(6) NULL,
    lease_until DATETIME(6) NULL,
    claim_version BIGINT NOT NULL DEFAULT 0,
    provider_message_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    failure_code VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mail_attempts_recipient_number (mail_recipient_id, attempt_no),
    UNIQUE KEY uk_mail_attempts_provider_message (provider_message_id),
    KEY ix_mail_attempts_due (status, next_attempt_at, id),
    KEY ix_mail_attempts_lease (status, lease_until, id),
    CONSTRAINT fk_mail_attempts_recipient FOREIGN KEY (mail_recipient_id)
        REFERENCES mail_recipients (id) ON DELETE CASCADE,
    CONSTRAINT ck_mail_attempts_numbers CHECK (attempt_no > 0 AND retry_count >= 0 AND claim_version >= 0),
    CONSTRAINT ck_mail_attempts_status CHECK (status IN
        ('PENDING', 'SENDING', 'RETRY_WAIT', 'ACCEPTED', 'DELIVERED', 'FAILED', 'BOUNCED', 'SKIPPED', 'NEEDS_REVIEW'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO mail_templates (name, sender_name, subject, body, created_at, updated_at) VALUES
    ('모집 시작 안내', '코테이토 COTATO', '코테이토 모집이 시작됐어요',
     '<p>코테이토 신규 회원 모집이 시작됐어요. <a href="https://recruit.cotato.kr/recruitments">모집 공고</a>에서 일정과 지원 방법을 확인해 주세요.</p>',
     UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    ('서류 합격 발표 안내', '코테이토 COTATO', '코테이토 서류 심사 결과를 확인해 주세요',
     '<p>코테이토 서류 심사 결과가 공개됐어요. <a href="https://recruit.cotato.kr/mypage">마이페이지</a>에서 결과를 확인해 주세요.</p>',
     UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    ('최종 합격 발표 안내', '코테이토 COTATO', '코테이토 최종 심사 결과를 확인해 주세요',
     '<p>코테이토 최종 심사 결과가 공개됐어요. <a href="https://recruit.cotato.kr/mypage">마이페이지</a>에서 결과를 확인해 주세요.</p>',
     UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
