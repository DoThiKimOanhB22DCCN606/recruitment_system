package com.rms.candidate.dto.response;

import java.util.List;

/**
 * What the AI matching model reads for one CV, used for ATS ranking, recommendations and their explanations.
 *
 * <p>{@code sections} are the scored sections in the order the model reads them; joining their {@code text} with
 * ". " gives the matching text. When {@code status} is UNREADABLE (no usable text in the PDF) the lists are empty
 * and the CV cannot be scored.
 *
 * @param skillText       every section of the CV, scored or not, for the rule-based skill check
 * @param experienceYears total years in the CV's experience section, overlapping periods merged
 */
public record CvMatchingProfileResponse(Long cvId, String status, List<MatchingProfileResponse.Section> sections,
        List<String> skills, double experienceYears, String skillText) {

    /** The matching text: the sections joined exactly as the AI service joins them for explanations. */
    public String text() {
        return String.join(". ", sections.stream().map(MatchingProfileResponse.Section::text).toList());
    }

    public boolean scorable() {
        return "OK".equals(status) && !sections.isEmpty();
    }
}
