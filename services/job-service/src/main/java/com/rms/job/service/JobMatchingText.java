package com.rms.job.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.rms.job.entity.Job;
import com.rms.job.entity.JobSkill;

/**
 * Builds the job-description text sent to the AI matching model.
 *
 * <p>This is the single source of job text for every matching feature (ATS candidate ranking
 * and candidate job recommendations), so the same candidate/job pair always gets the same score.
 *
 * <p>The bi-encoder reads only its first 128 tokens and silently drops the rest, so fields are
 * ordered from most to least discriminative: title, then skills, then requirements, then the
 * free-form description. Long descriptions are therefore the part that gets truncated.
 */
public final class JobMatchingText {

    private JobMatchingText() {
    }

    public static String build(Job job) {
        List<String> skills = job.getSkills() == null ? List.of() : job.getSkills().stream()
                .map(JobSkill::getSkill)
                .filter(Objects::nonNull)
                .toList();
        return build(job.getTitle(), skills, job.getRequirements(), job.getDescription());
    }

    public static String build(String title, List<String> skills, String requirements, String description) {
        List<String> parts = new ArrayList<>();
        add(parts, title);
        if (skills != null) {
            add(parts, String.join(", ", skills.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList()));
        }
        add(parts, requirements);
        add(parts, description);
        return String.join(". ", parts);
    }

    private static void add(List<String> parts, String value) {
        if (value == null) {
            return;
        }
        // Drop tags, collapse whitespace and trailing punctuation (parts are joined with ". ").
        String clean = value.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim().replaceAll("[\\s.;,:]+$", "");
        if (!clean.isEmpty()) {
            parts.add(clean);
        }
    }
}
