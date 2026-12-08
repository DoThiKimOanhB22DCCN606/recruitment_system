package com.rms.common.matching;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class MatchExplanationRulesTest {

    @Test
    void skillOverlapIgnoresCaseSpacesAndPunctuation() {
        var overlap = MatchExplanationRules.skillOverlap(
                List.of("Node.js", "Spring Boot", "C#", "C++"),
                List.of("nodejs", "springboot", "C#", "Figma"));

        assertThat(overlap.matched()).containsExactly("Node.js", "Spring Boot", "C#");
        assertThat(overlap.missing()).containsExactly("C++");
        assertThat(overlap.extra()).containsExactly("Figma");
    }

    @Test
    void skillOverlapHandlesMissingAndBlankSkills() {
        var overlap = MatchExplanationRules.skillOverlap(null, Arrays.asList("Java", " ", null));

        assertThat(overlap.matched()).isEmpty();
        assertThat(overlap.missing()).isEmpty();
        assertThat(overlap.extra()).containsExactly("Java");
    }

    @Test
    void seniorityFitComparesYearsWithTheJobLevel() {
        assertThat(MatchExplanationRules.seniorityFit("JUNIOR", 1.5).fit()).isEqualTo("FIT");
        assertThat(MatchExplanationRules.seniorityFit("MID", 1.0).fit()).isEqualTo("BELOW");
        assertThat(MatchExplanationRules.seniorityFit("MID", 6.0).fit()).isEqualTo("ABOVE");
        assertThat(MatchExplanationRules.seniorityFit("lead", 12).fit()).isEqualTo("FIT");
        assertThat(MatchExplanationRules.seniorityFit("LEAD", 12).expectedRange()).isEqualTo("7+");
        assertThat(MatchExplanationRules.seniorityFit("MID", 3).expectedRange()).isEqualTo("2–5");
    }

    @Test
    void seniorityIsUnknownWithoutAJobLevel() {
        assertThat(MatchExplanationRules.seniorityFit(null, 3).fit()).isEqualTo("UNKNOWN");
        assertThat(MatchExplanationRules.seniorityFit("ARCHITECT", 3).fit()).isEqualTo("UNKNOWN");
    }
}
