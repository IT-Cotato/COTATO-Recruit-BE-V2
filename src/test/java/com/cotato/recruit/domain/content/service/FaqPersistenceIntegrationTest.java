package com.cotato.recruit.domain.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.MasterBootstrapCommand;
import com.cotato.recruit.api.content.dto.PublicFaqCategoryResponse;
import com.cotato.recruit.domain.content.entity.Faq;
import com.cotato.recruit.domain.content.service.FaqManagementService.CategoryInput;
import com.cotato.recruit.domain.content.service.FaqManagementService.FaqInput;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import com.cotato.recruit.support.MySqlTestConfiguration;
import jakarta.persistence.EntityManagerFactory;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = MasterBootstrapCommand.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import({MySqlTestConfiguration.class, MemberLoginService.class, FaqManagementService.class, FaqQueryService.class})
class FaqPersistenceIntegrationTest {

    @Autowired FaqManagementService management;
    @Autowired FaqQueryService queries;
    @Autowired MemberLoginService logins;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory factory;
    private Member actor;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM faqs");
        jdbc.update("DELETE FROM faq_categories");
        jdbc.update("DELETE FROM member_role_histories");
        jdbc.update("DELETE FROM members");
        long id = logins.login(new GoogleProfile("faq-admin", "faq@example.test", "운영진")).getId();
        jdbc.update("UPDATE members SET role='ADMIN' WHERE id=?", id);
        actor = logins.currentMember(id);
    }

    @Test
    void savesMixedFaqSnapshotAndKeepsOtherCategoriesUntouched() {
        var categories = createCategories("공통", "Design");
        long first = categories.get(0).id();
        long second = categories.get(1).id();
        var original = management.saveFaqs(actor, first, List.of(
                new FaqInput(null, "삭제할 질문", "답변"), new FaqInput(null, "남길 질문", "답변")));
        var untouched = management.saveFaqs(actor, second, List.of(new FaqInput(null, "다른 구분", "그대로")));
        var retainedId = original.get(1).getId();

        var saved = management.saveFaqs(actor, first, List.of(
                new FaqInput(retainedId, "수정 질문", "첫 줄\n둘째 줄"), new FaqInput(null, "새 질문", "답변")));

        assertThat(saved).extracting(Faq::getSortOrder).containsExactly(0, 1);
        assertThat(saved.get(0).getId()).isEqualTo(retainedId);
        assertThat(management.listFaqs(actor, first)).extracting(Faq::getQuestion)
                .containsExactly("수정 질문", "새 질문");
        assertThat(management.listFaqs(actor, first).get(0).getAnswer()).isEqualTo("첫 줄\n둘째 줄");
        assertThat(management.listFaqs(actor, second)).extracting(Faq::getId)
                .containsExactly(untouched.get(0).getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faqs WHERE id=?", Long.class,
                original.get(0).getId())).isZero();
        assertThat(management.listCategories(actor)).extracting(FaqManagementService.CategoryView::faqCount)
                .containsExactly(2L, 1L);
    }

    @Test
    void swapsUniqueNamesWithoutReplacingCategoryOrFaqIds() {
        var categories = createCategories("공통", "Design");
        long first = categories.get(0).id();
        long second = categories.get(1).id();
        long faq = management.saveFaqs(actor, first, List.of(new FaqInput(null, "질문", "답변"))).get(0).getId();

        management.saveCategories(actor, List.of(new CategoryInput(second, "공통"), new CategoryInput(first, "Design")));

        assertThat(management.listCategories(actor)).extracting(FaqManagementService.CategoryView::id)
                .containsExactly(second, first);
        assertThat(management.listCategories(actor)).extracting(FaqManagementService.CategoryView::name)
                .containsExactly("공통", "Design");
        assertThat(management.listFaqs(actor, first).get(0).getId()).isEqualTo(faq);
    }

    @Test
    void mysqlNameConflictRollsBackDeletedCategoriesCascadesAndTemporaryRenames() {
        var categories = createCategories("원래 이름", "삭제 예정");
        long first = categories.get(0).id();
        long omitted = categories.get(1).id();
        long faq = management.saveFaqs(actor, omitted, List.of(new FaqInput(null, "보존할 질문", "답변")))
                .get(0).getId();

        assertError(() -> management.saveCategories(actor, List.of(
                new CategoryInput(first, "Design"), new CategoryInput(null, "design"))),
                ErrorCode.FAQ_CATEGORY_NAME_CONFLICT);

        assertThat(management.listCategories(actor)).extracting(FaqManagementService.CategoryView::name)
                .containsExactly("원래 이름", "삭제 예정");
        assertThat(management.listFaqs(actor, omitted)).extracting(Faq::getId).containsExactly(faq);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_categories", Long.class)).isEqualTo(2);
    }

    @Test
    void categoryDeletionCascadesButFaqSnapshotDeletionKeepsCategory() {
        var categories = createCategories("공통", "Design");
        long first = categories.get(0).id();
        long second = categories.get(1).id();
        management.saveFaqs(actor, first, List.of(new FaqInput(null, "질문1", "답변")));
        management.saveFaqs(actor, second, List.of(new FaqInput(null, "질문2", "답변")));

        management.saveFaqs(actor, first, List.of());
        assertThat(management.listCategories(actor)).hasSize(2);
        assertThat(management.listFaqs(actor, first)).isEmpty();
        management.saveCategories(actor, List.of(new CategoryInput(first, "공통")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faqs", Long.class)).isZero();
        management.saveCategories(actor, List.of());
        assertThat(management.listCategories(actor)).isEmpty();
        assertThat(queries.list()).isEmpty();
    }

    @Test
    void invalidOrRepeatedFaqIdsCannotDeleteOrMoveExistingAnswers() {
        var categories = createCategories("공통", "Design");
        long first = categories.get(0).id();
        long second = categories.get(1).id();
        long own = management.saveFaqs(actor, first, List.of(new FaqInput(null, "보존", "답변"))).get(0).getId();
        long foreign = management.saveFaqs(actor, second, List.of(new FaqInput(null, "다른 구분", "답변")))
                .get(0).getId();

        assertError(() -> management.saveFaqs(actor, first, List.of(new FaqInput(foreign, "이동", "답변"))),
                ErrorCode.FAQ_INVALID_REFERENCE);
        assertError(() -> management.saveFaqs(actor, first, List.of(
                new FaqInput(own, "변경1", "답변"), new FaqInput(own, "변경2", "답변"))),
                ErrorCode.FAQ_INVALID_REFERENCE);
        assertThat(management.listFaqs(actor, first).get(0).getQuestion()).isEqualTo("보존");
        assertThat(management.listFaqs(actor, second).get(0).getId()).isEqualTo(foreign);
    }

    @Test
    void publicQuerySortsBothLevelsOmitsEmptyCategoriesAndFetchesWithoutNPlusOne() {
        var categories = createCategories("빈 구분", "Design", "공통");
        long design = categories.get(1).id();
        long common = categories.get(2).id();
        var questions = management.saveFaqs(actor, common, List.of(
                new FaqInput(null, "뒤로", "답변"), new FaqInput(null, "앞으로", "답변")));
        management.saveFaqs(actor, common, List.of(
                new FaqInput(questions.get(1).getId(), "앞으로", "첫 줄\n둘째 줄"),
                new FaqInput(questions.get(0).getId(), "뒤로", "답변")));
        management.saveFaqs(actor, design, List.of(new FaqInput(null, "Design 질문", "답변")));
        var statistics = factory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        var result = queries.list().stream().map(PublicFaqCategoryResponse::from).toList();

        assertThat(result).extracting(PublicFaqCategoryResponse::id).containsExactly(design, common);
        assertThat(result.get(1).faqs()).extracting(PublicFaqCategoryResponse.Item::question)
                .containsExactly("앞으로", "뒤로");
        assertThat(result.get(1).faqs().get(0).answer()).isEqualTo("첫 줄\n둘째 줄");
        assertThat(statistics.getPrepareStatementCount()).isOne();
    }

    @Test
    void concurrentFaqSnapshotsAreSerializedInsteadOfAccumulatingBothLists() throws Exception {
        long category = createCategories("공통").get(0).id();
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return management.saveFaqs(actor, category, List.of(new FaqInput(null, "첫 저장", "답변")));
            });
            var second = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return management.saveFaqs(actor, category, List.of(new FaqInput(null, "둘째 저장", "답변")));
            });
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        var result = management.listFaqs(actor, category);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getQuestion()).isIn("첫 저장", "둘째 저장");
    }

    private List<FaqManagementService.CategoryView> createCategories(String... names) {
        return management.saveCategories(actor,
                Arrays.stream(names).map(name -> new CategoryInput(null, name)).toList());
    }

    private void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(RecruitException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
