-- 모집 공고, 지원서, 심사, 발표, 화면 콘텐츠, 메일, 업로드 파일 테이블.
-- 일시(DATETIME)는 UTC 로 저장한다. enum 값은 엔터티의 enum 이름과 같아야 한다.

CREATE TABLE stored_files (
    id BIGINT NOT NULL AUTO_INCREMENT,
    object_key VARCHAR(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    page_count INT NULL,
    public_access BOOLEAN NOT NULL DEFAULT FALSE,
    uploaded_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_stored_files_object_key (object_key),
    CONSTRAINT fk_stored_files_uploader FOREIGN KEY (uploaded_by) REFERENCES members (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 임시저장은 필수값 없이 저장하므로 입력값 컬럼은 NULL 을 허용한다. 공개 조건은 서비스가 검사한다.
CREATE TABLE recruitments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    generation INT NULL,
    part VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NULL,
    recruitment_type VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(50) NULL,
    regular_session VARCHAR(100) NULL,
    activity_period VARCHAR(100) NULL,
    content MEDIUMTEXT NULL,
    application_start_at DATETIME(6) NULL,
    application_end_at DATETIME(6) NULL,
    document_result_at DATETIME(6) NULL,
    interview_start_date DATE NULL,
    interview_end_date DATE NULL,
    final_result_at DATETIME(6) NULL,
    publish_status VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    closed_early_at DATETIME(6) NULL,
    deleted_at DATETIME(6) NULL,
    created_by BIGINT NOT NULL,
    updated_by BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_recruitments_creator FOREIGN KEY (created_by) REFERENCES members (id),
    CONSTRAINT fk_recruitments_updater FOREIGN KEY (updated_by) REFERENCES members (id),
    CONSTRAINT ck_recruitments_part CHECK (part IN ('PRODUCT_MANAGER', 'DESIGN', 'FRONTEND', 'BACKEND')),
    CONSTRAINT ck_recruitments_type CHECK (recruitment_type IN ('REGULAR', 'ADDITIONAL')),
    CONSTRAINT ck_recruitments_publish_status CHECK (publish_status IN ('DRAFT', 'PUBLISHED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE recruitment_schedules (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recruitment_id BIGINT NOT NULL,
    name VARCHAR(50) NOT NULL,
    start_at DATETIME(6) NOT NULL,
    end_at DATETIME(6) NULL,
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_recruitment_schedules_recruitment FOREIGN KEY (recruitment_id)
        REFERENCES recruitments (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 저장할 때마다 새 행을 만든다. 기존 행은 고치지 않는다.
CREATE TABLE application_forms (
    id BIGINT NOT NULL AUTO_INCREMENT,
    part VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version_no INT NOT NULL,
    terms_version INT NOT NULL,
    content JSON NOT NULL,
    saved_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_application_forms_part_version (part, version_no),
    CONSTRAINT fk_application_forms_saver FOREIGN KEY (saved_by) REFERENCES members (id),
    CONSTRAINT ck_application_forms_part CHECK (part IN ('PRODUCT_MANAGER', 'DESIGN', 'FRONTEND', 'BACKEND'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- submitted_generation 은 제출한 지원서만 값을 가진다. 임시저장은 여러 개, 제출은 한 기수에 하나만 허용한다.
CREATE TABLE applications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recruitment_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    form_id BIGINT NOT NULL,
    generation INT NOT NULL,
    part VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    answers JSON NULL,
    applicant_name VARCHAR(50) NULL,
    school VARCHAR(50) NULL,
    privacy_agreed_at DATETIME(6) NULL,
    submitted_at DATETIME(6) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    submitted_generation INT GENERATED ALWAYS AS
        (CASE WHEN status = 'SUBMITTED' THEN generation ELSE NULL END) VIRTUAL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_applications_member_recruitment (member_id, recruitment_id),
    UNIQUE KEY uk_applications_member_submitted_generation (member_id, submitted_generation),
    CONSTRAINT fk_applications_recruitment FOREIGN KEY (recruitment_id) REFERENCES recruitments (id),
    CONSTRAINT fk_applications_member FOREIGN KEY (member_id) REFERENCES members (id),
    CONSTRAINT fk_applications_form FOREIGN KEY (form_id) REFERENCES application_forms (id),
    CONSTRAINT ck_applications_part CHECK (part IN ('PRODUCT_MANAGER', 'DESIGN', 'FRONTEND', 'BACKEND')),
    CONSTRAINT ck_applications_status CHECK (status IN ('DRAFT', 'SUBMITTED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE application_evaluations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    application_id BIGINT NOT NULL,
    evaluator_id BIGINT NOT NULL,
    decision VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    memo VARCHAR(300) NULL,
    memo_saved_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_evaluations_application_evaluator (application_id, evaluator_id),
    CONSTRAINT fk_evaluations_application FOREIGN KEY (application_id) REFERENCES applications (id),
    CONSTRAINT fk_evaluations_evaluator FOREIGN KEY (evaluator_id) REFERENCES members (id),
    CONSTRAINT ck_evaluations_decision CHECK (decision IN ('UNREVIEWED', 'PASS', 'FAIL', 'HOLD'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 예비합격과 예비 순위는 2차(INTERVIEW)에만 있다. 파트 안의 순위 중복은 서비스가 검사한다.
CREATE TABLE screening_results (
    id BIGINT NOT NULL AUTO_INCREMENT,
    application_id BIGINT NOT NULL,
    stage VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    decision VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    waitlist_rank INT NULL,
    decided_by BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_screening_results_application_stage (application_id, stage),
    CONSTRAINT fk_screening_results_application FOREIGN KEY (application_id) REFERENCES applications (id),
    CONSTRAINT fk_screening_results_decider FOREIGN KEY (decided_by) REFERENCES members (id),
    CONSTRAINT ck_screening_results_stage CHECK (stage IN ('DOCUMENT', 'INTERVIEW')),
    CONSTRAINT ck_screening_results_decision CHECK (decision IN ('UNREVIEWED', 'PASS', 'FAIL', 'WAITLIST', 'HOLD')),
    CONSTRAINT ck_screening_results_waitlist_stage CHECK (decision <> 'WAITLIST' OR stage = 'INTERVIEW'),
    CONSTRAINT ck_screening_results_waitlist_rank CHECK (
        waitlist_rank IS NULL OR (decision = 'WAITLIST' AND waitlist_rank >= 1))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE screening_completions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recruitment_id BIGINT NOT NULL,
    stage VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    completed_at DATETIME(6) NOT NULL,
    completed_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_screening_completions_recruitment_stage (recruitment_id, stage),
    CONSTRAINT fk_screening_completions_recruitment FOREIGN KEY (recruitment_id) REFERENCES recruitments (id),
    CONSTRAINT fk_screening_completions_completer FOREIGN KEY (completed_by) REFERENCES members (id),
    CONSTRAINT ck_screening_completions_stage CHECK (stage IN ('DOCUMENT', 'INTERVIEW'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE announcements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recruitment_id BIGINT NOT NULL,
    result_type VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    image_file_id BIGINT NULL,
    body MEDIUMTEXT NULL,
    button_text VARCHAR(30) NULL,
    button_url VARCHAR(500) NULL,
    publish_status VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    published_at DATETIME(6) NULL,
    updated_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_announcements_recruitment_result (recruitment_id, result_type),
    CONSTRAINT fk_announcements_recruitment FOREIGN KEY (recruitment_id) REFERENCES recruitments (id),
    CONSTRAINT fk_announcements_image FOREIGN KEY (image_file_id) REFERENCES stored_files (id),
    CONSTRAINT fk_announcements_updater FOREIGN KEY (updated_by) REFERENCES members (id),
    CONSTRAINT ck_announcements_result_type CHECK (result_type IN
        ('DOCUMENT_PASS', 'DOCUMENT_FAIL', 'FINAL_PASS', 'FINAL_WAITLIST', 'FINAL_FAIL')),
    CONSTRAINT ck_announcements_publish_status CHECK (publish_status IN ('DRAFT', 'PUBLISHED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE faq_categories (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(30) NOT NULL,
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_faq_categories_name (name)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE faqs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    category_id BIGINT NOT NULL,
    question VARCHAR(80) NOT NULL,
    answer VARCHAR(1000) NOT NULL,
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_faqs_category FOREIGN KEY (category_id) REFERENCES faq_categories (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE banners (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    file_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_banners_type (type),
    CONSTRAINT fk_banners_file FOREIGN KEY (file_id) REFERENCES stored_files (id),
    CONSTRAINT ck_banners_type CHECK (type IN ('LOGIN', 'MYPAGE', 'HOME'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE contact_links (
    id BIGINT NOT NULL AUTO_INCREMENT,
    channel_name VARCHAR(30) NOT NULL,
    display_text VARCHAR(50) NOT NULL,
    url VARCHAR(500) NOT NULL,
    sort_order INT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE mail_templates (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    sender_name VARCHAR(50) NOT NULL,
    subject VARCHAR(80) NOT NULL,
    body MEDIUMTEXT NOT NULL,
    updated_by BIGINT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_mail_templates_updater FOREIGN KEY (updated_by) REFERENCES members (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 템플릿을 지워도 발송 내역은 남는다. 템플릿 이름은 template_name 에 복사해 둔다.
CREATE TABLE mails (
    id BIGINT NOT NULL AUTO_INCREMENT,
    template_id BIGINT NULL,
    template_name VARCHAR(100) NULL,
    sender_name VARCHAR(50) NOT NULL,
    subject VARCHAR(80) NOT NULL,
    body MEDIUMTEXT NOT NULL,
    status VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    scheduled_at DATETIME(6) NULL,
    sent_at DATETIME(6) NULL,
    sender_id BIGINT NOT NULL,
    generation INT NULL,
    recipient_groups JSON NULL,
    direct_emails JSON NULL,
    excluded_emails JSON NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_mails_status_scheduled (status, scheduled_at),
    CONSTRAINT fk_mails_template FOREIGN KEY (template_id) REFERENCES mail_templates (id) ON DELETE SET NULL,
    CONSTRAINT fk_mails_sender FOREIGN KEY (sender_id) REFERENCES members (id),
    CONSTRAINT ck_mails_status CHECK (status IN ('SCHEDULED', 'SENDING', 'SENT', 'CANCELED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE mail_recipients (
    id BIGINT NOT NULL AUTO_INCREMENT,
    mail_id BIGINT NOT NULL,
    email VARCHAR(320) NOT NULL,
    recipient_group VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NULL,
    result VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    failure_reason VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mail_recipients_mail_email (mail_id, email),
    CONSTRAINT fk_mail_recipients_mail FOREIGN KEY (mail_id) REFERENCES mails (id) ON DELETE CASCADE,
    CONSTRAINT ck_mail_recipients_group CHECK (recipient_group IN
        ('PRE_SUBSCRIBER', 'APPLICANT', 'DOCUMENT_PASS', 'FINAL_PASS')),
    CONSTRAINT ck_mail_recipients_result CHECK (result IN ('PENDING', 'SUCCESS', 'FAILED'))
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pre_subscribers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(320) NOT NULL,
    unsubscribed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_pre_subscribers_email (email)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
