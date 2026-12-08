package com.rms.job.search;

import com.rms.job.document.JobDocument;
import com.rms.job.entity.JobStatus;
import com.rms.job.repository.JobRepository;
import com.rms.job.repository.search.JobSearchRepository;
import com.rms.job.service.JobMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class JobSearchIndexInitializer implements ApplicationRunner {

    private final JobRepository jobRepository;
    private final JobSearchRepository jobSearchRepository;
    private final JobMapper jobMapper;

    @Override
    @Transactional(readOnly = true)
    public void run(ApplicationArguments args) {
        List<JobDocument> documents = jobRepository
                .findByStatusIn(List.of(JobStatus.PUBLISHED, JobStatus.CLOSED), Pageable.unpaged())
                .getContent()
                .stream()
                .map(jobMapper::toDocument)
                .toList();
        if (!documents.isEmpty()) {
            jobSearchRepository.saveAll(documents);
        }
        log.info("Indexed {} published or closed jobs for search", documents.size());
    }
}
