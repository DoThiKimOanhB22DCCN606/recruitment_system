package com.rms.candidate.dto.response;

/** Types shared by the AI matching responses. */
public final class MatchingProfileResponse {

    private MatchingProfileResponse() {
    }

    /**
     * One part of the text the AI model reads, e.g. key "skills", label "Kỹ năng". Sections are sent in the
     * order the model reads them; joining their texts with ". " gives the matching text.
     */
    public record Section(String key, String label, String text) {}
}
