package com.rms.common.matching;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Rule-based signals shown next to the AI explanation. They are transparent heuristics, not model
 * output, and never change the AI score.
 */
public final class MatchExplanationRules {

    private MatchExplanationRules() {
    }

    public record SkillOverlap(List<String> matched, List<String> missing, List<String> extra) {}

    /**
     * @param fit           FIT, BELOW (less experience than the level expects), ABOVE (more), or UNKNOWN
     * @param jobLevel      the job's experience level, e.g. JUNIOR; null when the job has none
     * @param expectedRange human-readable expected years, e.g. "0–2"
     */
    public record SeniorityFit(String fit, String jobLevel, double candidateYears, String expectedRange) {}

    /** Compares skills ignoring case, spaces and punctuation, so "Node.js" matches "nodejs". */
    public static SkillOverlap skillOverlap(List<String> jobSkills, List<String> candidateSkills) {
        Map<String, String> job = byKey(jobSkills);
        Map<String, String> candidate = byKey(candidateSkills);
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        job.forEach((key, name) -> (candidate.containsKey(key) ? matched : missing).add(name));
        List<String> extra = candidate.entrySet().stream()
                .filter(entry -> !job.containsKey(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();
        return new SkillOverlap(matched, missing, extra);
    }

    /** Expected years per level: INTERN 0–1, JUNIOR 0–2, MID 2–5, SENIOR 5–10, LEAD 7+. */
    public static SeniorityFit seniorityFit(String jobLevel, double candidateYears) {
        if (jobLevel == null || jobLevel.isBlank()) {
            return new SeniorityFit("UNKNOWN", null, candidateYears, null);
        }
        String level = jobLevel.trim().toUpperCase(Locale.ROOT);
        double[] range = switch (level) {
            case "INTERN" -> new double[] {0, 1};
            case "JUNIOR" -> new double[] {0, 2};
            case "MID" -> new double[] {2, 5};
            case "SENIOR" -> new double[] {5, 10};
            case "LEAD" -> new double[] {7, Double.POSITIVE_INFINITY};
            default -> null;
        };
        if (range == null) {
            return new SeniorityFit("UNKNOWN", level, candidateYears, null);
        }
        String fit = candidateYears < range[0] ? "BELOW" : candidateYears > range[1] ? "ABOVE" : "FIT";
        String expected = Double.isInfinite(range[1])
                ? format(range[0]) + "+"
                : format(range[0]) + "–" + format(range[1]);
        return new SeniorityFit(fit, level, candidateYears, expected);
    }

    private static Map<String, String> byKey(List<String> skills) {
        Map<String, String> result = new LinkedHashMap<>();
        if (skills == null) return result;
        for (String skill : skills) {
            if (skill == null || skill.isBlank()) continue;
            String key = skill.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}+#]", "");
            if (!key.isEmpty()) result.putIfAbsent(key, skill.trim());
        }
        return result;
    }

    private static String format(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
