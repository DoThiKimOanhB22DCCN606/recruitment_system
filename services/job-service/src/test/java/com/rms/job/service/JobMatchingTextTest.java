package com.rms.job.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class JobMatchingTextTest {

    @Test
    void ordersFieldsByPrioritySoTruncationDropsTheDescriptionFirst() {
        String text = JobMatchingText.build("Backend Engineer", List.of("Java", "Spring Boot"),
                "3 years Java", "Long company description");

        assertThat(text).isEqualTo("Backend Engineer. Java, Spring Boot. 3 years Java. Long company description");
        assertThat(text.indexOf("Java, Spring Boot")).isLessThan(text.indexOf("3 years Java"));
        assertThat(text.indexOf("3 years Java")).isLessThan(text.indexOf("Long company description"));
    }

    @Test
    void skipsMissingFieldsAndBlankSkills() {
        String text = JobMatchingText.build("Designer", Arrays.asList("Figma", " ", null), null, "  ");

        assertThat(text).isEqualTo("Designer. Figma");
    }

    @Test
    void stripsHtmlAndCollapsesWhitespaceToSaveModelTokens() {
        String text = JobMatchingText.build("QA", List.of(), "<ul><li>Selenium</li>\n\n<li>API testing</li></ul>", null);

        assertThat(text).isEqualTo("QA. Selenium API testing");
    }

    @Test
    void doesNotDoublePunctuationWhenAFieldEndsWithAPeriod() {
        String text = JobMatchingText.build("Java Dev", List.of(), "5+ years Java.", "Join us.");

        assertThat(text).isEqualTo("Java Dev. 5+ years Java. Join us");
    }
}
