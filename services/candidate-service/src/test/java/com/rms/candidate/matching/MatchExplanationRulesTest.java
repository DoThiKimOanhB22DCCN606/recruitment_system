package com.rms.candidate.matching;

import com.rms.common.matching.MatchExplanationRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The skill check that reads the CV text (shared/rms-common), tested here as that module has no tests. */
class MatchExplanationRulesTest {

    private static final String CV = "Java Spring Boot Developer. Java, SQL. Built REST services with Spring Boot "
            + "and PostgreSQL; CI/CD with GitHub Actions; Node.js tooling. Ready to go live with C# services.";

    @Test
    void jobSkillsMentionedAnywhereInTheCvCountAsMatched() {
        var overlap = MatchExplanationRules.skillOverlap(
                List.of("Java", "SpringBoot", "postgresql", "CI/CD", "Node.js", "Kafka"), List.of("Java", "SQL"), CV);

        assertThat(overlap.matched()).containsExactly("Java", "SpringBoot", "postgresql", "CI/CD", "Node.js");
        assertThat(overlap.missing()).containsExactly("Kafka");
        assertThat(overlap.extra()).containsExactly("SQL");
    }

    @Test
    void wordsMustMatchWhole() {
        var overlap = MatchExplanationRules.skillOverlap(List.of("JavaScript", "Spring"), List.of(), "Java developer, Springfield");

        assertThat(overlap.missing()).containsExactly("JavaScript", "Spring");
    }

    @Test
    void shortSkillsMustMatchTheirSpelling() {
        // "go live" is not the Go language; "C#" is written as is.
        var overlap = MatchExplanationRules.skillOverlap(List.of("Go", "C#", "R"), List.of(), CV);

        assertThat(overlap.matched()).containsExactly("C#");
        assertThat(overlap.missing()).containsExactly("Go", "R");
    }

    @Test
    void withoutCvTextOnlyTheSkillsListCounts() {
        var overlap = MatchExplanationRules.skillOverlap(List.of("Java", "Kafka"), List.of("java"), null);

        assertThat(overlap.matched()).containsExactly("Java");
        assertThat(overlap.missing()).containsExactly("Kafka");
    }
}
