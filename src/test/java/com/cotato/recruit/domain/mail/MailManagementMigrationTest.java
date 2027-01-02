package com.cotato.recruit.domain.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

class MailManagementMigrationTest {

    @Test
    void upgradesV5MailDataAndAddsAKeyForEachDeliveryAttempt() {
        try (var mysql = new MySQLContainer("mysql:8.4")) {
            mysql.start();
            var source = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
            var jdbc = new JdbcTemplate(source);
            Flyway.configure().dataSource(source).target("5").load().migrate();
            jdbc.update("INSERT INTO members (id, google_sub, email) VALUES (10, 'migration', 'operator@example.test')");
            jdbc.update("""
                    INSERT INTO mail_templates (id, name, sender_name, subject, body, updated_by)
                    VALUES (10, '기존 템플릿', '운영진', '기존 제목', '<p>기존 본문</p>', 10)
                    """);
            jdbc.update("""
                    INSERT INTO mails (id, template_id, template_name, sender_name, subject, body, status, sender_id)
                    VALUES (10, 10, '예약 당시 이름', '운영진', '예약 제목', '<p>예약 본문</p>', 'SCHEDULED', 10)
                    """);
            jdbc.update("""
                    INSERT INTO mail_recipients (id, mail_id, email, result)
                    VALUES (10, 10, 'recipient@example.test', 'PENDING')
                    """);

            var latest = Flyway.configure().dataSource(source).load();
            latest.migrate();
            latest.validate();

            assertThat(latest.info().current().getVersion().getVersion()).isEqualTo("6");
            assertThat(jdbc.queryForList("SELECT name FROM mail_templates", String.class)).containsExactlyInAnyOrder(
                    "기존 템플릿", "모집 시작 안내", "서류 합격 발표 안내", "최종 합격 발표 안내");
            assertThat(jdbc.queryForObject("SELECT version FROM mail_templates WHERE id = 10", Long.class)).isZero();
            assertThat(jdbc.queryForMap("SELECT template_name, body, status FROM mails WHERE id = 10"))
                    .containsEntry("template_name", "예약 당시 이름")
                    .containsEntry("body", "<p>예약 본문</p>")
                    .containsEntry("status", "SCHEDULED");
            assertThat(jdbc.queryForObject("SELECT result FROM mail_recipients WHERE id = 10", String.class))
                    .isEqualTo("PENDING");

            var insertMail = """
                    INSERT INTO mails (sender_name, subject, body, status, sender_id, idempotency_key)
                    VALUES ('운영진', '즉시 발송', '<p>본문</p>', 'QUEUED', 10, 'request-10')
                    """;
            assertThat(jdbc.update(insertMail)).isOne();
            assertThatThrownBy(() -> jdbc.update(insertMail)).isInstanceOf(DuplicateKeyException.class);

            var insertAttempt = """
                    INSERT INTO mail_delivery_attempts (mail_recipient_id, attempt_no, status)
                    VALUES (10, ?, 'PENDING')
                    """;
            assertThat(jdbc.update(insertAttempt, 1)).isOne();
            assertThatThrownBy(() -> jdbc.update(insertAttempt, 1)).isInstanceOf(DuplicateKeyException.class);
            assertThat(jdbc.update(insertAttempt, 2)).isOne();
        }
    }
}
