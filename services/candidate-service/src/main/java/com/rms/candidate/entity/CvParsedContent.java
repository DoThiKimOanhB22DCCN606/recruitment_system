package com.rms.candidate.entity;

/** JSON values stored on {@link CandidateCv} from the AI service's CV parse. */
public final class CvParsedContent {

    private CvParsedContent() {
    }

    public static final String STATUS_OK = "OK";
    public static final String STATUS_UNREADABLE = "UNREADABLE";

    /**
     * One part of the CV text, e.g. key "skills", label "Kỹ năng". {@code scored} says whether the model reads
     * it; the other sections (experience details, projects, ...) only feed the rule-based skill check. Null
     * (stored before the flag existed) counts as scored.
     */
    public record Section(String key, String label, String text, Boolean scored) {
        public Section(String key, String label, String text) {
            this(key, label, text, null);
        }

        public boolean isScored() {
            return !Boolean.FALSE.equals(scored);
        }
    }

    /** A period of work experience; {@code end} is null while it is ongoing. Both are "YYYY-MM". */
    public record Period(String start, String end) {}
}
