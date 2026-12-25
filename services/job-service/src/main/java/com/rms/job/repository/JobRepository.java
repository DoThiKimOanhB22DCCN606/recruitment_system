package com.rms.job.repository;

import com.rms.job.entity.Job;
import com.rms.job.entity.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface JobRepository extends JpaRepository<Job, Long> {

    // Serialize concurrent creates for one employer until the draft is committed.
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(:lockKey)", nativeQuery = true)
    int lockJobCreation(@Param("lockKey") long lockKey);

    @Query(value = """
        SELECT id FROM jobs
        WHERE tenant_id = :tenantId AND status <> 'CLOSED' AND vacancies = :vacancies
          AND lower(trim(regexp_replace(title, '[[:space:]]+', ' ', 'g'))) = :title
          AND lower(trim(regexp_replace(location, '[[:space:]]+', ' ', 'g'))) = :location
          AND lower(trim(regexp_replace(description, '[[:space:]]+', ' ', 'g'))) = :description
        ORDER BY id DESC LIMIT 1
        """, nativeQuery = true)
    java.util.Optional<Long> findDuplicateJobId(@Param("tenantId") java.util.UUID tenantId,
            @Param("vacancies") int vacancies, @Param("title") String title,
            @Param("location") String location, @Param("description") String description);

    List<Job> findByTenantId(java.util.UUID tenantId);
    Page<Job> findByTenantId(java.util.UUID tenantId, Pageable pageable);
    Page<Job> findByTenantIdAndStatus(java.util.UUID tenantId, JobStatus status, Pageable pageable);
    java.util.Optional<Job> findByIdAndTenantId(Long id, java.util.UUID tenantId);

    /**
     * Full-text search using PostgreSQL tsvector/tsquery (GIN indexed) combined
     * with optional filters. `:keyword` is passed through plainto_tsquery so users
     * can type natural phrases. Empty/blank filter params are treated as "no filter"
     * via the (:param IS NULL OR ...) pattern.
     */
    @Query(value = """
        SELECT j.* FROM jobs j
        WHERE j.status = 'PUBLISHED'
          AND (:keyword IS NULL OR j.search_vector @@ plainto_tsquery('simple', :keyword))
          AND (:location IS NULL OR j.location ILIKE CONCAT('%', :location, '%'))
          AND (:employmentType IS NULL OR j.employment_type = :employmentType)
          AND (:experienceLevel IS NULL OR j.experience_level = :experienceLevel)
          AND (:workType IS NULL OR j.work_type = :workType)
          AND (:categoryId IS NULL OR j.category_id = :categoryId)
          AND (:salaryMin IS NULL OR j.salary_max IS NULL OR j.salary_max >= :salaryMin)
          AND (:salaryMax IS NULL OR j.salary_min IS NULL OR j.salary_min <= :salaryMax)
        ORDER BY
          CASE WHEN :keyword IS NULL THEN 0
               ELSE ts_rank(j.search_vector, plainto_tsquery('simple', :keyword)) END DESC,
          j.published_at DESC
        """,
        countQuery = """
        SELECT count(*) FROM jobs j
        WHERE j.status = 'PUBLISHED'
          AND (:keyword IS NULL OR j.search_vector @@ plainto_tsquery('simple', :keyword))
          AND (:location IS NULL OR j.location ILIKE CONCAT('%', :location, '%'))
          AND (:employmentType IS NULL OR j.employment_type = :employmentType)
          AND (:experienceLevel IS NULL OR j.experience_level = :experienceLevel)
          AND (:workType IS NULL OR j.work_type = :workType)
          AND (:categoryId IS NULL OR j.category_id = :categoryId)
          AND (:salaryMin IS NULL OR j.salary_max IS NULL OR j.salary_max >= :salaryMin)
          AND (:salaryMax IS NULL OR j.salary_min IS NULL OR j.salary_min <= :salaryMax)
        """,
        nativeQuery = true)
    Page<Job> search(
            @Param("keyword") String keyword,
            @Param("location") String location,
            @Param("employmentType") String employmentType,
            @Param("experienceLevel") String experienceLevel,
            @Param("workType") String workType,
            @Param("categoryId") Long categoryId,
            @Param("salaryMin") java.math.BigDecimal salaryMin,
            @Param("salaryMax") java.math.BigDecimal salaryMax,
            Pageable pageable
    );

    @Query("SELECT j FROM Job j WHERE j.status = :status AND j.expiresAt IS NOT NULL AND j.expiresAt <= :now")
    List<Job> findExpiredJobs(@Param("status") JobStatus status, @Param("now") LocalDateTime now);

    Page<Job> findByStatus(JobStatus status, Pageable pageable);
    Page<Job> findByStatusIn(List<JobStatus> statuses, Pageable pageable);
}
