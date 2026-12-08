package com.rms.job.search;

import com.rms.job.document.JobDocument;
import com.rms.job.entity.Job;
import com.rms.job.entity.JobStatus;
import com.rms.job.repository.JobRepository;
import com.rms.job.repository.search.JobSearchRepository;
import com.rms.job.service.JobMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobSearchIndexInitializerTest {

    @Mock
    private JobRepository jobRepository;

    @Mock
    private JobSearchRepository jobSearchRepository;

    @Mock
    private JobMapper jobMapper;

    @InjectMocks
    private JobSearchIndexInitializer initializer;

    @Test
    void indexesPublishedAndClosedJobsOnStartup() {
        Job job = new Job();
        JobDocument document = new JobDocument();
        when(jobRepository.findByStatusIn(
                List.of(JobStatus.PUBLISHED, JobStatus.CLOSED), Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(job)));
        when(jobMapper.toDocument(job)).thenReturn(document);

        initializer.run(null);

        verify(jobSearchRepository).saveAll(List.of(document));
    }
}
