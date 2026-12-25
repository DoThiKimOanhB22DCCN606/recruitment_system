package com.rms.candidate.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "candidate_cvs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CandidateCv {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "object_key", nullable = false)
    private String objectKey;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "content_type")
    private String contentType;

    @Column(name = "extracted_text", columnDefinition = "TEXT")
    private String extractedText;

    @Column(name = "is_default")
    private boolean isDefault;

    @CreationTimestamp
    @Column(name = "uploaded_at", updatable = false)
    private LocalDateTime uploadedAt;

    /** OK or UNREADABLE (see {@link CvParsedContent}); null until the CV has been parsed. */
    @Column(name = "parse_status", length = 20)
    private String parseStatus;

    @Column(name = "parse_reason", length = 50)
    private String parseReason;

    @Column(name = "parser_version")
    private Integer parserVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parsed_sections", columnDefinition = "jsonb")
    private List<CvParsedContent.Section> parsedSections;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parsed_skills", columnDefinition = "jsonb")
    private List<String> parsedSkills;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "experience_periods", columnDefinition = "jsonb")
    private List<CvParsedContent.Period> experiencePeriods;

    @Column(name = "parsed_at")
    private LocalDateTime parsedAt;
}
