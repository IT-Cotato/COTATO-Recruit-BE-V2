package com.cotato.recruit.api.admin.content.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class FaqRequestValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    @Test
    void validatesNestedFaqFieldsAndRejectsNullItems() {
        assertThat(VALIDATOR.validate(new SaveFaqsRequest(List.of(
                new SaveFaqsRequest.Item(-1L, " ", "답".repeat(1001)))))).hasSize(3);
        assertThat(VALIDATOR.validate(new SaveFaqsRequest(List.of(
                new SaveFaqsRequest.Item(null, "질".repeat(81), "\n"))))).hasSize(2);
        assertThat(VALIDATOR.validate(new SaveFaqsRequest(Arrays.asList((SaveFaqsRequest.Item) null))))
                .isNotEmpty();
        assertThat(VALIDATOR.validate(new SaveFaqsRequest(null))).isNotEmpty();
    }

    @Test
    void acceptsEmptySnapshotAndBoundaryLengthMultilineText() {
        assertThat(VALIDATOR.validate(new SaveFaqsRequest(List.of()))).isEmpty();
        assertThat(VALIDATOR.validate(new SaveFaqsRequest(List.of(
                new SaveFaqsRequest.Item(null, "질".repeat(80), "답".repeat(998) + "\n끝"))))).isEmpty();
    }

    @Test
    void validatesNestedCategoryFieldsAndAcceptsFullDeletion() {
        assertThat(VALIDATOR.validate(new SaveFaqCategoriesRequest(List.of(
                new SaveFaqCategoriesRequest.Item(0L, " "))))).hasSize(2);
        assertThat(VALIDATOR.validate(new SaveFaqCategoriesRequest(List.of(
                new SaveFaqCategoriesRequest.Item(null, "가".repeat(31)))))).isNotEmpty();
        assertThat(VALIDATOR.validate(new SaveFaqCategoriesRequest(
                Arrays.asList((SaveFaqCategoriesRequest.Item) null)))).isNotEmpty();
        assertThat(VALIDATOR.validate(new SaveFaqCategoriesRequest(null))).isNotEmpty();
        assertThat(VALIDATOR.validate(new SaveFaqCategoriesRequest(List.of()))).isEmpty();
    }
}
