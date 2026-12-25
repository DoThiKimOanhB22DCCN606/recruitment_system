package com.rms.interview.service;

import static com.rms.interview.exception.ApiExceptionHandler.ApiException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import com.rms.interview.dto.InterviewDtos.CreateInterviewRequest;
import com.rms.interview.dto.InterviewDtos.InterviewResponse;
import com.rms.interview.dto.InterviewDtos.TimeSlotRequest;
import com.rms.interview.dto.InterviewDtos.UpdateInterviewRequest;
import com.rms.interview.config.RequestContext;
import com.rms.interview.entity.Interview;
import com.rms.interview.entity.InterviewTimeSlot;
import com.rms.interview.entity.InterviewStatus;
import com.rms.interview.client.InternalServiceClient;
import com.rms.interview.messaging.NotificationEvent;
import com.rms.interview.messaging.NotificationPublisher;
import com.rms.interview.repository.InterviewRepository;
import com.rms.interview.repository.InterviewFeedbackRepository;
import com.rms.interview.dto.InterviewFeedbackDtos.FeedbackRequest;
import com.rms.interview.dto.InterviewFeedbackDtos.FeedbackResponse;
import com.rms.interview.entity.InterviewFeedback;

@Service
public class InterviewService {

    private final InterviewRepository repository;
    private final InterviewFeedbackRepository feedbackRepository;
    private final InternalServiceClient internalClient;
    private final NotificationPublisher notifications;
    private final JdbcTemplate jdbcTemplate;

    public InterviewService(
            InterviewRepository repository,
            InterviewFeedbackRepository feedbackRepository,
            InternalServiceClient internalClient,
            NotificationPublisher notifications,
            JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.feedbackRepository = feedbackRepository;
        this.internalClient = internalClient;
        this.notifications = notifications;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public InterviewResponse create(CreateInterviewRequest request) {
        UUID tenantId = requireEmployerTenant();
        boolean candidateChoosesSlot = request.timeSlots() != null && !request.timeSlots().isEmpty();
        InternalServiceClient.ApplicationDetails applicationDetails = null;
        InternalServiceClient.ApplicationContext application;
        if (candidateChoosesSlot) {
            application = internalClient.getApplicationContext(request.applicationId());
        } else {
            applicationDetails = internalClient.getApplication(request.applicationId());
            application = applicationDetails == null ? null : applicationDetails.context();
        }
        if (application == null || !tenantId.equals(application.tenantId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ERR_APPLICATION_NOT_FOUND",
                    "Không tìm thấy hồ sơ ứng tuyển trong doanh nghiệp này.");
        }
        if (!"ACTIVE".equals(application.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_APPLICATION_NOT_ACTIVE",
                    "Chỉ có thể tạo lịch phỏng vấn cho hồ sơ ứng tuyển đang được xử lý.");
        }
        LocalDate scheduledDate = request.scheduledDate();
        java.time.LocalTime startTime = request.startTime();
        if (!candidateChoosesSlot && (scheduledDate == null || startTime == null) && request.scheduledAt() != null) {
            LocalDateTime localDateTime = LocalDateTime.ofInstant(
                    request.scheduledAt(), ZoneId.of("Asia/Ho_Chi_Minh"));
            scheduledDate = localDateTime.toLocalDate();
            startTime = localDateTime.toLocalTime();
        }
        if (candidateChoosesSlot) {
            validateTimeSlots(request.timeSlots());
        } else {
            if (scheduledDate == null || startTime == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_TIME_REQUIRED",
                        "Vui lòng thêm ít nhất một khung giờ để ứng viên lựa chọn.");
            }
            validateFuture(scheduledDate, startTime);
        }

        Set<UUID> interviewerIds = new LinkedHashSet<>();
        if (request.interviewerIds() != null) interviewerIds.addAll(request.interviewerIds());
        if (request.interviewerEmails() != null) interviewerIds.addAll(resolveInterviewerEmails(request.interviewerEmails(), tenantId));
        if (interviewerIds.isEmpty()) interviewerIds.add(RequestContext.userId());
        validateInterviewers(interviewerIds, tenantId);

        String locationOrUrl = request.meetingUrl() != null && !request.meetingUrl().isBlank()
                ? request.meetingUrl().trim()
                : request.location() != null && !request.location().isBlank()
                        ? request.location().trim() : request.locationOrUrl();

        Interview interview = new Interview();
        interview.setApplicationId(request.applicationId());
        interview.setTenantId(tenantId);
        interview.setCandidateId(application.candidateId());
        interview.setScheduledDate(candidateChoosesSlot ? null : scheduledDate);
        interview.setStartTime(candidateChoosesSlot ? null : startTime);
        interview.setDurationMinutes(request.durationMinutes());
        interview.setInterviewType(request.interviewType());
        interview.setLocationOrUrl(locationOrUrl);
        interview.setLocation(request.location());
        interview.setMeetingUrl(request.meetingUrl());
        interview.setNotes(request.notes());
        interview.setCreatedBy(RequestContext.userId());
        interview.setParticipantIds(interviewerIds);
        if (candidateChoosesSlot) {
            interview.setTimeSlots(request.timeSlots().stream()
                    .map(slot -> new InterviewTimeSlot(slot.date(), slot.startTime(), slot.endTime()))
                    .toList());
            interview.setStatus(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
            rejectSlotsWhereCandidateBusy(interview, application.candidateId());
            rejectSlotsWhereInterviewerBusy(interview);
        } else {
            LocalDateTime proposedStart = LocalDateTime.of(scheduledDate, startTime);
            LocalDateTime proposedEnd = proposedStart.plusMinutes(request.durationMinutes());
            lockCandidate(application.candidateId());
            rejectIfCandidateBusy(interview, application.candidateId(), proposedStart, proposedEnd);
            lockInterviewers(interviewerIds);
            rejectIfInterviewerBusy(interview, proposedStart, proposedEnd);
        }
        interview = repository.save(interview);

        if (candidateChoosesSlot) {
            publishSlotOptionsNotification(interview, application.candidateId());
        } else {
            publishScheduleNotifications(interview, applicationDetails, "INTERVIEW_SCHEDULED");
        }
        return InterviewResponse.from(interview);
    }

    private Interview lockCandidateInterview(UUID interviewId) {
        String role = RequestContext.role().replaceFirst("(?i)^ROLE_", "");
        if (!"CANDIDATE".equalsIgnoreCase(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ERR_INSUFFICIENT_PERMISSION",
                    "Chỉ ứng viên được mời mới có thể phản hồi lịch phỏng vấn.");
        }
        Interview interview = repository.findForUpdate(interviewId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ERR_INTERVIEW_NOT_FOUND",
                        "Không tìm thấy lịch phỏng vấn."));
        UUID candidateId = RequestContext.userId();
        if (interview.getCandidateId() == null || !candidateId.equals(interview.getCandidateId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ERR_INTERVIEW_NOT_FOUND",
                    "Không tìm thấy lịch phỏng vấn.");
        }
        return interview;
    }

    @Transactional
    public InterviewResponse candidateReply(UUID id, String message, Instant updatedAt, boolean decline) {
        Interview interview = lockCandidateInterview(id);
        checkVersion(interview, updatedAt);
        LocalDateTime now = LocalDateTime.now();
        boolean open = switch (interview.getStatus()) {
            case SCHEDULED -> LocalDateTime.of(interview.getScheduledDate(), interview.getStartTime()).isAfter(now);
            case AWAITING_CANDIDATE_SELECTION, RESCHEDULE_REQUESTED -> interview.getTimeSlots().stream()
                    .anyMatch(slot -> LocalDateTime.of(slot.getDate(), slot.getStartTime()).isAfter(now));
            default -> false;
        };
        if (!open || (!decline && interview.getStatus() == InterviewStatus.RESCHEDULE_REQUESTED)) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_REPLY_CLOSED",
                    "Lịch phỏng vấn này không còn nhận phản hồi.");
        }
        String note = message == null ? "" : message.strip();
        if (note.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_MESSAGE_REQUIRED",
                    decline ? "Vui lòng nhập lý do từ chối phỏng vấn."
                            : "Vui lòng mô tả thời gian bạn có thể tham gia.");
        }
        interview.setCandidateMessage(note.isEmpty() ? null : note);
        interview.setStatus(decline ? InterviewStatus.DECLINED : InterviewStatus.RESCHEDULE_REQUESTED);
        interview.setUpdatedAt(Instant.now());
        repository.save(interview);
        InternalServiceClient.ApplicationDetails application = null;
        try {
            application = internalClient.getApplication(interview.getApplicationId(), interview.getTenantId());
        } catch (RuntimeException ignored) {
            // A reply notification should still be sent if application details are temporarily unavailable.
        }
        String candidate = application == null ? "Ứng viên"
                : displayName(application.candidateName(), application.candidateEmail(), "Ứng viên");
        String jobTitle = "vị trí tuyển dụng";
        if (application != null && application.jobId() != null) {
            try {
                var job = internalClient.getJobDetails(application.jobId());
                if (job != null && job.title() != null && !job.title().isBlank()) jobTitle = job.title().trim();
            } catch (RuntimeException ignored) {
                // Keep the notification useful even when the Job service is unavailable.
            }
        }
        Set<UUID> recipients = new LinkedHashSet<>(interview.getParticipantIds());
        recipients.add(interview.getCreatedBy());
        String title = decline
                ? candidate + " đã từ chối phỏng vấn"
                : candidate + " đề nghị đổi lịch phỏng vấn";
        String notificationMessage = decline
                ? "Ứng viên " + candidate + " đã từ chối phỏng vấn cho vị trí \"" + jobTitle + "\"."
                        + (note.isBlank() ? "" : " Lý do: \"" + note + "\".")
                : "Ứng viên " + candidate + " đề nghị đổi lịch phỏng vấn cho vị trí \"" + jobTitle
                        + "\" với lý do: \"" + note + "\".";
        if (notificationMessage.length() > 1000) notificationMessage = notificationMessage.substring(0, 1000);
        for (UUID recipient : recipients) {
            if (recipient != null) notifications.publish(new NotificationEvent(interview.getTenantId(), recipient,
                    decline ? "INTERVIEW_DECLINED" : "INTERVIEW_RESCHEDULE_REQUESTED", "INTERVIEW", id,
                    title, notificationMessage));
        }
        return InterviewResponse.from(interview);
    }

    @Transactional
    public InterviewResponse selectTimeSlot(UUID interviewId, int slotIndex, Instant updatedAt) {
        Interview interview = lockCandidateInterview(interviewId);
        UUID candidateId = RequestContext.userId();
        if (interview.getStatus() != InterviewStatus.AWAITING_CANDIDATE_SELECTION) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_SLOT_CLOSED",
                    "Lịch phỏng vấn này đã ngừng nhận lựa chọn khung giờ.");
        }
        checkVersion(interview, updatedAt);
        if (slotIndex < 0 || slotIndex >= interview.getTimeSlots().size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_SLOT_INVALID",
                    "Vui lòng chọn một khung giờ có trong danh sách.");
        }

        InterviewTimeSlot selected = interview.getTimeSlots().get(slotIndex);
        validateFuture(selected.getDate(), selected.getStartTime());
        LocalDateTime startsAt = LocalDateTime.of(selected.getDate(), selected.getStartTime());
        LocalDateTime endsAt = LocalDateTime.of(selected.getDate(), selected.getEndTime());
        lockCandidate(candidateId);
        rejectIfOverlapping(interview, candidateId, startsAt, endsAt);
        // Another interview with the same interviewer may have been confirmed for this slot after
        // it was proposed, so re-check under the interviewers' locks before confirming.
        lockInterviewers(interview.getParticipantIds());
        if (interviewerBusy(interview, startsAt, endsAt)) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_SLOT_TAKEN",
                    "Khung giờ này vừa được người phỏng vấn dùng cho một lịch khác. Vui lòng chọn khung giờ khác.");
        }

        interview.setScheduledDate(selected.getDate());
        interview.setStartTime(selected.getStartTime());
        interview.setDurationMinutes(Math.toIntExact(Duration.between(startsAt, endsAt).toMinutes()));
        interview.setCandidateSelectedSlotIndex(slotIndex);
        interview.setStatus(InterviewStatus.SCHEDULED);
        interview.setUpdatedAt(Instant.now());
        interview = repository.save(interview);
        publishSlotSelectedNotification(interview, candidateId, startsAt, endsAt);
        return InterviewResponse.from(interview);
    }

    @Transactional(readOnly = true)
    public InterviewResponse get(UUID id) {
        Interview interview = requireInterview(id);
        List<String> emails = interview.getParticipantIds().stream().map(idValue -> {
            try {
                var user = internalClient.getUser(idValue, interview.getTenantId());
                return user == null ? null : user.email();
            } catch (org.springframework.web.client.HttpClientErrorException.NotFound exception) {
                return null;
            }
        }).filter(email -> email != null && !email.isBlank()).toList();
        return InterviewResponse.from(interview, emails);
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> list() {
        UUID tenantId = requireEmployerTenant();
        return repository.findByTenantIdOrderByScheduledDateAscStartTimeAsc(tenantId).stream()
                .map(InterviewResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> listForCurrentCandidate() {
        String role = RequestContext.role().replaceFirst("(?i)^ROLE_", "");
        if (!"CANDIDATE".equalsIgnoreCase(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ERR_INSUFFICIENT_PERMISSION",
                    "Chỉ ứng viên mới có thể xem lịch phỏng vấn của mình.");
        }
        List<UUID> applicationIds = internalClient.getCandidateApplicationIds(RequestContext.userId());
        if (applicationIds.isEmpty()) {
            return List.of();
        }
        return repository.findByApplicationIdInOrderByScheduledDateAscStartTimeAsc(applicationIds).stream()
                .map(InterviewResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> listByApplication(UUID applicationId) {
        UUID tenantId = requireEmployerTenant();
        return repository.findByApplicationIdAndTenantIdOrderByScheduledDateAscStartTimeAsc(
                        applicationId, tenantId).stream()
                .map(InterviewResponse::from)
                .toList();
    }

    @Transactional
    public InterviewResponse update(UUID id, UpdateInterviewRequest request) {
        Interview interview = lockEmployerInterview(id);
        UUID tenantId = interview.getTenantId();
        assertEditable(interview);
        checkVersion(interview, request.updatedAt());

        boolean awaitingSelection = interview.getStatus() == InterviewStatus.AWAITING_CANDIDATE_SELECTION;
        if (interview.getStatus() == InterviewStatus.RESCHEDULE_REQUESTED) {
            if (request.timeSlots() == null || request.timeSlots().isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_SLOTS_REQUIRED",
                        "Vui lòng gửi khung giờ mới cho ứng viên.");
            }
            awaitingSelection = true;
            interview.setStatus(InterviewStatus.AWAITING_CANDIDATE_SELECTION);
            interview.setScheduledDate(null);
            interview.setStartTime(null);
            interview.setCandidateSelectedSlotIndex(null);
            interview.setCandidateMessage(null);
        }
        if (awaitingSelection && request.timeSlots() != null) {
            validateTimeSlots(request.timeSlots());
            interview.getTimeSlots().clear();
            for (TimeSlotRequest slot : request.timeSlots()) {
                interview.getTimeSlots().add(new InterviewTimeSlot(slot.date(), slot.startTime(), slot.endTime()));
            }
        }
        if (!awaitingSelection) {
            rescheduleConfirmedInterview(interview, request);
        }

        Set<UUID> interviewers = request.interviewerEmails() == null
                ? request.interviewerIds() : resolveInterviewerEmails(request.interviewerEmails(), tenantId);
        if (interviewers != null) {
            if (interviewers.isEmpty()) interviewers = Set.of(RequestContext.userId());
            validateInterviewers(interviewers, tenantId);
            interview.getParticipantIds().clear();
            interview.getParticipantIds().addAll(interviewers);
        }
        // Check against the final interviewer set, since both the time and the interviewers may change here.
        if (awaitingSelection) {
            if (request.timeSlots() != null && interview.getCandidateId() != null) {
                rejectSlotsWhereCandidateBusy(interview, interview.getCandidateId());
            }
            if (request.timeSlots() != null || interviewers != null) {
                rejectSlotsWhereInterviewerBusy(interview);
            }
        } else if (interviewers != null || request.scheduledDate() != null
                || request.startTime() != null || request.durationMinutes() != null) {
            LocalDateTime startsAt = LocalDateTime.of(interview.getScheduledDate(), interview.getStartTime());
            lockInterviewers(interview.getParticipantIds());
            rejectIfInterviewerBusy(interview, startsAt, startsAt.plusMinutes(interview.getDurationMinutes()));
        }
        if (request.interviewType() != null) interview.setInterviewType(request.interviewType());
        if (request.location() != null || request.meetingUrl() != null) {
            if (request.location() != null) interview.setLocation(request.location().trim());
            if (request.meetingUrl() != null) interview.setMeetingUrl(request.meetingUrl().trim());
            interview.setLocationOrUrl(interview.getMeetingUrl() != null && !interview.getMeetingUrl().isBlank()
                    ? interview.getMeetingUrl() : interview.getLocation());
        } else if (request.locationOrUrl() != null) {
            String place = request.locationOrUrl().trim();
            boolean link = place.matches("(?i)^https?://.*");
            interview.setLocationOrUrl(place);
            interview.setLocation(link ? null : place);
            interview.setMeetingUrl(link ? place : null);
        }
        if (request.notes() != null) interview.setNotes(request.notes());
        interview.setUpdatedAt(Instant.now());
        interview = repository.save(interview);

        if (awaitingSelection) {
            publishSlotOptionsNotification(interview, interview.getCandidateId());
        } else {
            var application = internalClient.getApplication(interview.getApplicationId());
            publishScheduleNotifications(interview, application, "INTERVIEW_UPDATED");
        }
        return InterviewResponse.from(interview);
    }

    private void rescheduleConfirmedInterview(Interview interview, UpdateInterviewRequest request) {
        if (request.timeSlots() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_SLOT_CLOSED",
                    "Lịch đã được xác nhận. Hãy cập nhật ngày giờ đã chốt.");
        }
        LocalDate date = request.scheduledDate() == null
                ? interview.getScheduledDate() : request.scheduledDate();
        var time = request.startTime() == null ? interview.getStartTime() : request.startTime();
        validateFuture(date, time);
        int updatedDuration = request.durationMinutes() == null
                ? interview.getDurationMinutes() : request.durationMinutes();
        if (interview.getCandidateId() != null) {
            LocalDateTime startsAt = LocalDateTime.of(date, time);
            lockCandidate(interview.getCandidateId());
            rejectIfCandidateBusy(interview, interview.getCandidateId(), startsAt,
                    startsAt.plusMinutes(updatedDuration));
        }

        interview.setScheduledDate(date);
        interview.setStartTime(time);
        interview.setDurationMinutes(updatedDuration);
    }

    @Transactional
    public InterviewResponse cancel(UUID id) {
        Interview interview = lockEmployerInterview(id);
        if (interview.getStatus() == InterviewStatus.CANCELLED) {
            return InterviewResponse.from(interview);
        }
        if (interview.getStatus() == InterviewStatus.DECLINED) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_DECLINED", "Ứng viên đã từ chối phỏng vấn.");
        }
        if (interview.getStatus() == InterviewStatus.COMPLETED) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_COMPLETED",
                    "Không thể hủy lịch phỏng vấn đã hoàn thành.");
        }

        interview.setStatus(InterviewStatus.CANCELLED);
        interview.setUpdatedAt(Instant.now());
        interview = repository.save(interview);
        var application = internalClient.getApplication(interview.getApplicationId());
        publishScheduleNotifications(interview, application, "INTERVIEW_CANCELLED");
        return InterviewResponse.from(interview);
    }

    @Transactional
    public FeedbackResponse submitFeedback(UUID interviewId, FeedbackRequest request) {
        Interview interview = requireInterview(interviewId);
        UUID reviewerId = RequestContext.userId();
        InterviewFeedback feedback = feedbackRepository
                .findByInterviewIdAndReviewerId(interviewId, reviewerId)
                .orElseGet(InterviewFeedback::new);
        feedback.setInterviewId(interviewId);
        feedback.setTenantId(interview.getTenantId());
        feedback.setReviewerId(reviewerId);
        feedback.setScore(request.score());
        feedback.setFeedback(request.feedback().trim());
        feedback.setRecommendation(request.recommendation());
        feedback.setUpdatedAt(Instant.now());
        return FeedbackResponse.from(feedbackRepository.save(feedback));
    }

    @Transactional(readOnly = true)
    public List<FeedbackResponse> getFeedbacks(UUID interviewId) {
        Interview interview = requireInterview(interviewId);
        return feedbackRepository.findByInterviewIdAndTenantIdOrderByCreatedAtDesc(
                        interview.getId(), interview.getTenantId()).stream()
                .map(FeedbackResponse::from)
                .toList();
    }

    private Interview requireInterview(UUID id) {
        return repository.findByIdAndTenantId(id, requireEmployerTenant())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ERR_INTERVIEW_NOT_FOUND",
                        "Không tìm thấy lịch phỏng vấn."));
    }

    private Interview lockEmployerInterview(UUID id) {
        UUID tenantId = requireEmployerTenant();
        return repository.findForUpdate(id).filter(item -> tenantId.equals(item.getTenantId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ERR_INTERVIEW_NOT_FOUND", "Không tìm thấy lịch phỏng vấn."));
    }

    private UUID requireEmployerTenant() {
        String role = RequestContext.role().replaceFirst("(?i)^ROLE_", "");
        if (!"RECRUITER".equalsIgnoreCase(role) && !"HR_ADMIN".equalsIgnoreCase(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ERR_INSUFFICIENT_PERMISSION",
                    "Chỉ nhà tuyển dụng hoặc quản trị viên nhân sự mới có quyền quản lý lịch phỏng vấn.");
        }
        UUID tenantId = RequestContext.tenantId();
        if (tenantId == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ERR_TENANT_REQUIRED",
                    "Tài khoản cần thuộc một doanh nghiệp để quản lý lịch phỏng vấn.");
        }
        return tenantId;
    }

    private void assertEditable(Interview interview) {
        if (interview.getStatus() == InterviewStatus.AWAITING_CANDIDATE_SELECTION
                || interview.getStatus() == InterviewStatus.RESCHEDULE_REQUESTED) return;
        if (interview.getStatus() != InterviewStatus.SCHEDULED) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_NOT_EDITABLE",
                    "Chỉ có thể chỉnh sửa lịch đang chờ chọn khung giờ hoặc đã lên lịch.");
        }
        if (LocalDateTime.of(interview.getScheduledDate(), interview.getStartTime())
                .isBefore(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_IN_PAST",
                    "Không thể chỉnh sửa lịch phỏng vấn đã qua.");
        }
    }

    private void checkVersion(Interview interview, Instant updatedAt) {
        if (updatedAt != null && !updatedAt.equals(interview.getUpdatedAt())) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_CHANGED",
                    "Lịch phỏng vấn đã thay đổi. Vui lòng tải lại để xem thông tin mới nhất.");
        }
    }

    private Set<UUID> resolveInterviewerEmails(List<String> emails, UUID tenantId) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (String email : emails) {
            if (email == null || email.isBlank()) continue;
            InternalServiceClient.UserDetails user;
            try {
                user = internalClient.getUserByEmail(email.trim(), tenantId);
            } catch (org.springframework.web.client.HttpClientErrorException.NotFound exception) {
                user = null;
            }
            if (user == null || !tenantId.equals(user.tenantId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEWER_INVALID",
                        "Không tìm thấy người phỏng vấn trong doanh nghiệp: " + email);
            }
            ids.add(user.id());
        }
        return ids;
    }

    private void validateFuture(LocalDate date, java.time.LocalTime time) {
        if (!LocalDateTime.of(date, time).isAfter(LocalDateTime.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_TIME_INVALID",
                    "Giờ bắt đầu phỏng vấn phải sau thời điểm hiện tại.");
        }
    }

    private void validateTimeSlots(List<TimeSlotRequest> slots) {
        for (int i = 0; i < slots.size(); i++) {
            TimeSlotRequest slot = slots.get(i);
            if (slot.date() == null || slot.startTime() == null || slot.endTime() == null
                    || !slot.endTime().isAfter(slot.startTime())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_SLOT_INVALID",
                        "Mỗi khung giờ phải có ngày và giờ kết thúc phải sau giờ bắt đầu.");
            }
            long minutes = Duration.between(slot.startTime(), slot.endTime()).toMinutes();
            if (minutes < 15 || minutes > 480) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_SLOT_DURATION",
                        "Mỗi khung giờ phỏng vấn phải kéo dài từ 15 phút đến 8 giờ.");
            }
            validateFuture(slot.date(), slot.startTime());
            for (int j = 0; j < i; j++) {
                TimeSlotRequest earlier = slots.get(j);
                boolean overlaps = earlier.date().equals(slot.date())
                        && earlier.startTime().isBefore(slot.endTime())
                        && slot.startTime().isBefore(earlier.endTime());
                if (overlaps) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEW_SLOT_OVERLAP",
                            "Các khung giờ phỏng vấn đề xuất không được chồng lên nhau. Vui lòng chỉnh lại giờ bắt đầu hoặc giờ kết thúc.");
                }
            }
        }
    }

    private void lockCandidate(UUID candidateId) {
        advisoryLock(candidateId.toString());
    }

    /** Locks in a fixed order (after the candidate lock) so concurrent bookings cannot deadlock. */
    private void lockInterviewers(Set<UUID> interviewerIds) {
        interviewerIds.stream().sorted().forEach(id -> advisoryLock("interviewer:" + id));
    }

    private boolean interviewerBusy(Interview proposed, LocalDateTime startsAt, LocalDateTime endsAt) {
        if (proposed.getParticipantIds().isEmpty()) return false;
        var nearbyDays = repository.findInterviewerConflicts(
                proposed.getParticipantIds(), InterviewStatus.SCHEDULED.name(),
                startsAt.toLocalDate().minusDays(1), endsAt.toLocalDate());
        return overlapsAny(nearbyDays, proposed, startsAt, endsAt);
    }

    private void rejectIfInterviewerBusy(Interview proposed, LocalDateTime startsAt, LocalDateTime endsAt) {
        if (interviewerBusy(proposed, startsAt, endsAt)) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEWER_TIME_CONFLICT",
                    "Người phỏng vấn đã có lịch phỏng vấn khác trong khung " + describe(startsAt, endsAt)
                            + ". Vui lòng chọn thời gian khác hoặc người phỏng vấn khác.");
        }
    }

    /** Rejects proposed slots that already clash with a confirmed interview of one of the interviewers. */
    private void rejectSlotsWhereInterviewerBusy(Interview proposed) {
        for (InterviewTimeSlot slot : proposed.getTimeSlots()) {
            LocalDateTime startsAt = LocalDateTime.of(slot.getDate(), slot.getStartTime());
            LocalDateTime endsAt = LocalDateTime.of(slot.getDate(), slot.getEndTime());
            rejectIfInterviewerBusy(proposed, startsAt, endsAt);
        }
    }

    private static String describe(LocalDateTime startsAt, LocalDateTime endsAt) {
        return startsAt.format(DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy"))
                + " - " + endsAt.format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    private static boolean overlapsAny(List<Interview> existingInterviews, Interview proposed,
            LocalDateTime startsAt, LocalDateTime endsAt) {
        return existingInterviews.stream()
                .filter(existing -> proposed.getId() == null || !existing.getId().equals(proposed.getId()))
                .filter(existing -> existing.getScheduledDate() != null && existing.getStartTime() != null)
                .anyMatch(existing -> {
                    LocalDateTime existingStart = LocalDateTime.of(
                            existing.getScheduledDate(), existing.getStartTime());
                    LocalDateTime existingEnd = existingStart.plusMinutes(existing.getDurationMinutes());
                    return existingStart.isBefore(endsAt) && startsAt.isBefore(existingEnd);
                });
    }

    private void advisoryLock(String key) {
        jdbcTemplate.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            try (var statement = connection.prepareStatement("SELECT pg_advisory_xact_lock(hashtext(?))")) {
                statement.setString(1, key);
                try (var result = statement.executeQuery()) {
                    if (result.next()) result.getObject(1);
                }
            }
            return null;
        });
    }

    /** Looks across all companies, so callers facing HR must not reveal anything about the clashing interview. */
    private boolean candidateBusy(Interview proposed, UUID candidateId, LocalDateTime startsAt, LocalDateTime endsAt) {
        var nearbyDays = repository.findPotentialConflicts(
                candidateId, InterviewStatus.SCHEDULED.name(),
                startsAt.toLocalDate().minusDays(1), endsAt.toLocalDate());
        return overlapsAny(nearbyDays, proposed, startsAt, endsAt);
    }

    /** HR-facing: neutral message, and no notification to a candidate who did nothing. */
    private void rejectIfCandidateBusy(Interview proposed, UUID candidateId,
            LocalDateTime startsAt, LocalDateTime endsAt) {
        if (candidateBusy(proposed, candidateId, startsAt, endsAt)) {
            throw new ApiException(HttpStatus.CONFLICT, "ERR_CANDIDATE_TIME_CONFLICT",
                    "Ứng viên đã có lịch bận trong khung giờ " + describe(startsAt, endsAt)
                            + ". Vui lòng chọn khung giờ khác.");
        }
    }

    private void rejectSlotsWhereCandidateBusy(Interview proposed, UUID candidateId) {
        for (InterviewTimeSlot slot : proposed.getTimeSlots()) {
            rejectIfCandidateBusy(proposed, candidateId,
                    LocalDateTime.of(slot.getDate(), slot.getStartTime()),
                    LocalDateTime.of(slot.getDate(), slot.getEndTime()));
        }
    }

    /** Candidate-facing check used when the candidate confirms a slot. */
    private void rejectIfOverlapping(Interview proposed, UUID candidateId,
            LocalDateTime startsAt, LocalDateTime endsAt) {
        if (candidateBusy(proposed, candidateId, startsAt, endsAt)) {
            notifications.publish(new NotificationEvent(proposed.getTenantId(), candidateId,
                    "INTERVIEW_SLOT_CONFLICT", "INTERVIEW", proposed.getId(),
                    "Khung giờ phỏng vấn bị trùng",
                    "Khung giờ " + describe(startsAt, endsAt)
                            + " trùng với một lịch phỏng vấn khác. Vui lòng chọn khung giờ khác."));
            throw new ApiException(HttpStatus.CONFLICT, "ERR_INTERVIEW_TIME_CONFLICT",
                    "Khung giờ này trùng với một lịch phỏng vấn khác của bạn. Vui lòng chọn khung giờ khác.");
        }
    }

    private void publishSlotOptionsNotification(Interview interview, UUID candidateId) {
        String options = interview.getTimeSlots().stream()
                .map(slot -> slot.getStartTime() + "-" + slot.getEndTime() + " ngày "
                        + slot.getDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .collect(java.util.stream.Collectors.joining(", "));
        notifications.publish(new NotificationEvent(interview.getTenantId(), candidateId,
                "INTERVIEW_SLOTS_PROPOSED", "INTERVIEW", interview.getId(),
                "Vui lòng chọn khung giờ phỏng vấn",
                "Nhà tuyển dụng đã đề xuất các khung giờ: " + options
                        + ". Vui lòng vào mục Lịch phỏng vấn để chọn một khung phù hợp."));
    }

    private void publishSlotSelectedNotification(Interview interview, UUID candidateId,
            LocalDateTime startsAt, LocalDateTime endsAt) {
        String when = startsAt.format(DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy"))
                + " - " + endsAt.format(DateTimeFormatter.ofPattern("HH:mm"));
        notifications.publish(new NotificationEvent(interview.getTenantId(), candidateId,
                "INTERVIEW_SLOT_SELECTED", "INTERVIEW", interview.getId(),
                "Bạn đã xác nhận lịch phỏng vấn",
                "Bạn đã chọn khung giờ phỏng vấn " + when + "."));
        for (UUID interviewerId : interview.getParticipantIds()) {
            notifications.publish(new NotificationEvent(interview.getTenantId(), interviewerId,
                    "INTERVIEW_SLOT_SELECTED", "INTERVIEW", interview.getId(),
                    "Ứng viên đã chọn khung giờ phỏng vấn",
                    "Ứng viên đã xác nhận khung giờ phỏng vấn " + when + "."));
        }
    }

    private void validateInterviewers(Set<UUID> interviewerIds, UUID tenantId) {
        for (UUID interviewerId : interviewerIds) {
            var user = internalClient.getUser(interviewerId, tenantId);
            boolean validRole = user != null
                    && ("RECRUITER".equals(user.role()) || "HR_ADMIN".equals(user.role()));
            if (!validRole || !tenantId.equals(user.tenantId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ERR_INTERVIEWER_INVALID",
                        "Người phỏng vấn phải là nhà tuyển dụng hoặc quản trị viên nhân sự thuộc cùng doanh nghiệp.");
            }
        }
    }

    private void publishScheduleNotifications(Interview interview,
                                              InternalServiceClient.ApplicationDetails application,
                                              String actionType) {
        String action = switch (actionType) {
            case "INTERVIEW_CANCELLED" -> "đã hủy";
            case "INTERVIEW_UPDATED" -> "đã cập nhật";
            default -> "đã lên lịch";
        };
        String title = switch (actionType) {
            case "INTERVIEW_CANCELLED" -> "Lịch phỏng vấn đã hủy";
            case "INTERVIEW_UPDATED" -> "Lịch phỏng vấn đã thay đổi";
            default -> "Có lịch phỏng vấn mới";
        };
        String actor = "phụ trách";
        try {
            var user = internalClient.getUser(RequestContext.userId(), interview.getTenantId());
            if (user != null) actor = displayName(user.fullName(), user.email(), actor);
        } catch (RuntimeException ignored) {
            // Notification delivery must continue when IAM is temporarily unavailable.
        }
        String candidate = displayName(application.candidateName(), application.candidateEmail(),
                "ứng viên");
        String when = LocalDateTime.of(interview.getScheduledDate(), interview.getStartTime())
                .format(DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy"));
        String location = interview.getLocationOrUrl() != null && !interview.getLocationOrUrl().isBlank()
                ? " Địa điểm/liên kết: " + interview.getLocationOrUrl() + "." : "";
        notifications.publish(new NotificationEvent(interview.getTenantId(), application.candidateId(),
                actionType, "INTERVIEW", interview.getId(), title,
                "Nhà tuyển dụng " + actor + " " + action + " lịch phỏng vấn của bạn lúc " + when + "." + location));
        for (UUID interviewerId : interview.getParticipantIds()) {
            notifications.publish(new NotificationEvent(interview.getTenantId(), interviewerId,
                    actionType, "INTERVIEW", interview.getId(), title,
                    "Nhà tuyển dụng " + actor + " " + action + " lịch phỏng vấn ứng viên "
                            + candidate + " lúc " + when + "." + location));
        }
    }

    private String displayName(String fullName, String email, String fallback) {
        if (fullName != null && !fullName.isBlank() && !"New Candidate".equalsIgnoreCase(fullName)) {
            return fullName.trim();
        }
        if (email != null && !email.isBlank() && !email.endsWith("@placeholder.local")) {
            return email;
        }
        return fallback;
    }
}
