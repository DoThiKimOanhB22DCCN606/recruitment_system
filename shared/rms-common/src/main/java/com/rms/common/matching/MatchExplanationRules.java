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

    /**
     * Like {@link #skillOverlap(List, List)}, but a job skill also counts as matched when the CV text mentions
     * it anywhere (a skill used in a job or project, not only in the skills list).
     *
     * <p>Matching is on whole words and runs of up to three words, so "Spring Boot" matches "spring boot" or
     * "SpringBoot" and "CI/CD" matches "CI/CD", while "Java" does not match "JavaScript". A skill of one or two
     * characters ("Go", "C", "R") must appear with the same spelling and case, so "go live" is not "Go".
     */
    public static SkillOverlap skillOverlap(List<String> jobSkills, List<String> candidateSkills, String candidateText) {
        Map<String, String> job = byKey(jobSkills);
        Map<String, String> candidate = byKey(candidateSkills);
        java.util.Set<String> mentioned = new java.util.HashSet<>();
        java.util.Set<String> shortWords = new java.util.HashSet<>();
        if (candidateText != null) {
            String[] words = candidateText.split("[\\s,;|/()\\[\\]{}:•·]+");
            List<String> keys = new ArrayList<>();
            for (String word : words) {
                String trimmed = word.replaceAll("^[.\\-–]+|[.\\-–]+$", "");
                keys.add(key(trimmed));
                shortWords.add(trimmed);
            }
            for (int start = 0; start < keys.size(); start++) {
                StringBuilder run = new StringBuilder();
                for (int length = 1; length <= 3 && start + length <= keys.size(); length++) {
                    run.append(keys.get(start + length - 1));
                    if (!run.isEmpty()) mentioned.add(run.toString());
                }
            }
        }
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        job.forEach((key, name) -> {
            boolean inText = key.length() <= 2 ? shortWords.contains(name) : mentioned.contains(key);
            (candidate.containsKey(key) || inText ? matched : missing).add(name);
        });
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
            String key = key(skill);
            if (!key.isEmpty()) result.putIfAbsent(key, skill.trim());
        }
        return result;
    }

    private static String key(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}+#]", "");
    }

    private static String format(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
