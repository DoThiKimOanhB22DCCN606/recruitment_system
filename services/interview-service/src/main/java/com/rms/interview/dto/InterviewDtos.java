package com.rms.interview.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.rms.interview.entity.Interview;
import com.rms.interview.entity.InterviewStatus;
import com.rms.interview.entity.InterviewType;
import com.rms.interview.entity.InterviewTimeSlot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

public final class InterviewDtos {

    private InterviewDtos() {
    }

    public record CreateInterviewRequest(
            @NotNull UUID applicationId,
            LocalDate scheduledDate,
            LocalTime startTime,
            @Min(15) @Max(480) int durationMinutes,
            @NotNull InterviewType interviewType,
            @Size(max = 500) String locationOrUrl,
            @Size(max = 2000) String notes,
            @Size(max = 10) Set<UUID> interviewerIds,
            Instant scheduledAt,
            @Size(max = 500) String meetingUrl,
            @Size(max = 500) String location,
            @Size(max = 10) List<@Size(max = 320) String> interviewerEmails,
            @Size(max = 10) List<@Valid TimeSlotRequest> timeSlots) {

        public CreateInterviewRequest(
                UUID applicationId, LocalDate scheduledDate, LocalTime startTime, int durationMinutes,
                InterviewType interviewType, String locationOrUrl, String notes, Set<UUID> interviewerIds) {
            this(applicationId, scheduledDate, startTime, durationMinutes, interviewType,
                    locationOrUrl, notes, interviewerIds, null, null, null, null, null);
        }
    }

    public record TimeSlotRequest(
            @NotNull LocalDate date,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime) {
    }

    public record SelectTimeSlotRequest(@NotNull @Min(0) Integer slotIndex, Instant updatedAt) {
    }

    public record UpdateInterviewRequest(
            LocalDate scheduledDate,
            LocalTime startTime,
            @Min(15) @Max(480) Integer durationMinutes,
            InterviewType interviewType,
            @Size(max = 500) String locationOrUrl,
            @Size(max = 2000) String notes,
            @Size(min = 1, max = 10) Set<UUID> interviewerIds,
            @Size(max = 10) List<@Size(max = 320) String> interviewerEmails,
            @Size(max = 500) String meetingUrl,
            @Size(max = 500) String location,
            @Size(min = 1, max = 10) List<@NotNull @Valid TimeSlotRequest> timeSlots,
            Instant updatedAt) {
    }

    public record CandidateReply(@Size(max = 1000) String message, @NotNull Instant updatedAt) {}

    public record InterviewResponse(
            UUID id,
            UUID applicationId,
            UUID tenantId,
            UUID candidateId,
            LocalDate scheduledDate,
            LocalTime startTime,
            int durationMinutes,
            InterviewType interviewType,
            String locationOrUrl,
            String location,
            String meetingUrl,
            String notes,
            InterviewStatus status,
            Set<UUID> interviewerIds,
            List<String> interviewerEmails,
            List<TimeSlotOption> timeSlots,
            Integer candidateSelectedSlotIndex,
            UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            String candidateMessage) {

        public static InterviewResponse from(Interview interview) {
            return from(interview, null);
        }

        public static InterviewResponse from(Interview interview, List<String> interviewerEmails) {
            return new InterviewResponse(
                    interview.getId(), interview.getApplicationId(), interview.getTenantId(),
                    interview.getCandidateId(),
                    interview.getScheduledDate(), interview.getStartTime(), interview.getDurationMinutes(),
                    interview.getInterviewType(), interview.getLocationOrUrl(), interview.getLocation(),
                    interview.getMeetingUrl(), interview.getNotes(),
                    interview.getStatus(), interview.getParticipantIds(), interviewerEmails,
                    interview.getTimeSlots().stream()
                            .map(slot -> new TimeSlotOption(slot.getDate(), slot.getStartTime(), slot.getEndTime()))
                            .toList(),
                    interview.getCandidateSelectedSlotIndex(), interview.getCreatedBy(),
                    interview.getCreatedAt(), interview.getUpdatedAt(), interview.getCandidateMessage());
        }
    }

    public record TimeSlotOption(LocalDate date, LocalTime startTime, LocalTime endTime) {
    }
}
