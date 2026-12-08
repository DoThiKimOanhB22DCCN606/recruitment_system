package com.rms.candidate.dto.response;

import java.util.List;

/**
 * Structured view of the text the AI matching model scores, used to explain a match.
 *
 * <p>{@code sections} are in the exact order and form used by the matching text: joining their
 * {@code text} with ". " gives {@code CandidateService#getMatchingText}.
 *
 * @param experienceYears total years of work experience, with overlapping periods merged
 */
public record MatchingProfileResponse(List<Section> sections, List<String> skills, double experienceYears) {

    public record Section(String key, String label, String text) {}
}
