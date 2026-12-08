# Recruitment Management System Database UML

## Table Count

The schema inventory was reconciled against the Flyway migrations and PostgreSQL bootstrap configuration.

| Schema | Business tables | Flyway history table | Physical tables |
|---|---:|---:|---:|
| `iam_db` | 8 | 1 | 9 |
| `candidate_db` | 9 | 1 | 10 |
| `company_db` | 4 | 1 | 5 |
| `job_db` | 6 | 1 | 7 |
| `ats_db` | 6 | 1 | 7 |
| `interview_db` | 4 | 1 | 5 |
| `offer_db` | 3 | 1 | 4 |
| **Total** | **40** | **7** | **47** |

The 40 business tables are the tables represented in the UML below. The seven
`flyway_schema_history` tables are migration metadata and are intentionally omitted from the domain diagram.

The PostgreSQL container was running during inspection, but the direct `psql` metadata query was blocked by
the execution environment's PowerShell safety check. Therefore, the count above is the migration-defined
schema count, not a claimed live catalog query result. Flyway is configured with `ddl-auto: validate`, so the
application expects the runtime database to match these migrations.

## PlantUML Class Diagram

```plantuml
@startuml

skinparam classAttributeIconSize 0
skinparam linetype ortho
skinparam shadowing false
skinparam class {
  BackgroundColor #6FCFF5
  BorderColor #1F4E79
  ArrowColor #1F4E79
}
hide circle
hide methods

' ---------------- IAM schema: iam_db ----------------

class Tenant {
  - id : UUID
  - name : String
  - status : String
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class User {
  - id : UUID
  - tenantId : UUID
  - email : String
  - fullName : String
  - passwordHash : String
  - role : String
  - status : String
  - failedLoginAttempts : int
  - lockoutUntil : Timestamp
  - privacyAcceptedAt : Timestamp
  - pendingCompanyName : String
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class RefreshToken {
  - id : UUID
  - userId : UUID
  - tokenHash : String
  - expiresAt : Timestamp
  - revoked : boolean
  - createdAt : Timestamp
}

class Invitation {
  - id : UUID
  - tenantId : UUID
  - invitedEmail : String
  - role : String
  - invitedBy : UUID
  - tokenHash : String
  - expiresAt : Timestamp
  - accepted : boolean
  - createdAt : Timestamp
}

class PasswordResetToken {
  - id : UUID
  - userId : UUID
  - tokenHash : String
  - expiresAt : Timestamp
  - used : boolean
  - createdAt : Timestamp
}

class EmailVerificationToken {
  - id : UUID
  - userId : UUID
  - tokenHash : String
  - expiresAt : Timestamp
  - used : boolean
  - createdAt : Timestamp
}

class IamAuditLog {
  - id : UUID
  - tenantId : UUID
  - actorId : UUID
  - actionType : String
  - entityType : String
  - entityId : String
  - beforeState : JSONB
  - afterState : JSONB
  - ipAddress : String
  - deviceInfo : String
  - createdAt : Timestamp
}

class CompanyApprovalEmail {
  - id : UUID
  - userId : UUID
  - recipientEmail : String
  - companyName : String
  - attemptCount : int
  - sentAt : Timestamp
  - createdAt : Timestamp
}

' ---------------- Candidate schema: candidate_db ----------------

class Candidate {
  - id : Long
  - userId : Long
  - userUuid : UUID
  - fullName : String
  - email : String
  - phone : String
  - dateOfBirth : Date
  - gender : String
  - address : String
  - headline : String
  - summary : Text
  - avatarUrl : String
  - openToWork : boolean
  - openToWorkUntil : Timestamp
  - warningSentAt : Timestamp
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class CandidateEducation {
  - id : Long
  - candidateId : Long
  - schoolName : String
  - degree : String
  - fieldOfStudy : String
  - startDate : Date
  - endDate : Date
  - description : Text
}

class CandidateExperience {
  - id : Long
  - candidateId : Long
  - companyName : String
  - jobTitle : String
  - startDate : Date
  - endDate : Date
  - isCurrent : boolean
  - description : Text
}

class CandidateSkill {
  - id : Long
  - candidateId : Long
  - skillName : String
  - proficiency : String
}

class CandidateCertificate {
  - id : Long
  - candidateId : Long
  - name : String
  - issuedBy : String
  - issuedDate : Date
  - expiryDate : Date
  - credentialUrl : String
}

class CandidateLanguage {
  - id : Long
  - candidateId : Long
  - language : String
  - proficiency : String
}

class CandidatePortfolioLink {
  - id : Long
  - candidateId : Long
  - title : String
  - url : String
}

class CandidateCv {
  - id : Long
  - candidateId : Long
  - fileName : String
  - objectKey : String
  - fileSize : Long
  - contentType : String
  - isDefault : boolean
  - uploadedAt : Timestamp
}

class Skill {
  - id : Long
  - name : String
}

' ---------------- Company schema: company_db ----------------

class Company {
  - id : Long
  - tenantId : UUID
  - ownerUserId : Long
  - ownerUserUuid : UUID
  - name : String
  - description : Text
  - industry : String
  - companySize : String
  - website : String
  - email : String
  - phone : String
  - logoObjectKey : String
  - taxCode : String
  - foundedYear : int
  - verified : boolean
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class CompanyLocation {
  - id : Long
  - companyId : Long
  - address : String
  - city : String
  - country : String
  - isHeadquarters : boolean
}

class CompanySocialLink {
  - id : Long
  - companyId : Long
  - platform : String
  - url : String
}

class CompanyImage {
  - id : Long
  - companyId : Long
  - objectKey : String
  - caption : String
  - uploadedAt : Timestamp
}

' ---------------- Job schema: job_db ----------------

class JobCategory {
  - id : Long
  - name : String
  - slug : String
  - createdAt : Timestamp
}

class Job {
  - id : Long
  - tenantId : UUID
  - recruiterId : UUID
  - companyId : Long
  - companyName : String
  - categoryId : Long
  - title : String
  - description : Text
  - requirements : Text
  - benefits : Text
  - location : String
  - salaryMin : Decimal
  - salaryMax : Decimal
  - salaryCurrency : String
  - employmentType : String
  - experienceLevel : String
  - workType : String
  - vacancies : int
  - status : String
  - publishedAt : Timestamp
  - expiresAt : Timestamp
  - closedAt : Timestamp
  - createdBy : Long
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class JobSkill {
  - id : Long
  - jobId : Long
  - skill : String
}

class JobTag {
  - id : Long
  - jobId : Long
  - tag : String
}

class JobStatusHistory {
  - id : Long
  - jobId : Long
  - fromStatus : String
  - toStatus : String
  - changedBy : Long
  - note : String
  - changedAt : Timestamp
}

class JobAuditLog {
  - id : UUID
  - tenantId : UUID
  - actorId : UUID
  - actionType : String
  - entityType : String
  - entityId : String
  - beforeState : JSONB
  - afterState : JSONB
  - createdAt : Timestamp
}

' ---------------- ATS schema: ats_db ----------------

class PipelineStage {
  - id : UUID
  - tenantId : UUID
  - jobId : UUID
  - name : String
  - sequenceOrder : int
  - terminal : boolean
  - terminalStatus : String
  - createdAt : Timestamp
}

class Application {
  - id : UUID
  - tenantId : UUID
  - jobId : UUID
  - candidateId : UUID
  - cvId : UUID
  - coverLetter : String
  - status : String
  - currentStageId : UUID
  - rejectionReason : String
  - appliedAt : Timestamp
  - updatedAt : Timestamp
}

class ApplicationStageHistory {
  - id : UUID
  - applicationId : UUID
  - fromStageId : UUID
  - toStageId : UUID
  - actorId : UUID
  - reason : String
  - createdAt : Timestamp
}

class AtsAuditLog {
  - id : UUID
  - tenantId : UUID
  - actorId : UUID
  - actionType : String
  - entityType : String
  - entityId : UUID
  - beforeState : JSONB
  - afterState : JSONB
  - ipAddress : String
  - deviceInfo : String
  - createdAt : Timestamp
}

class Notification {
  - id : UUID
  - tenantId : UUID
  - recipientUserId : UUID
  - actionType : String
  - entityType : String
  - entityId : UUID
  - title : String
  - message : String
  - read : boolean
  - createdAt : Timestamp
  - readAt : Timestamp
}

class IdempotencyKey {
  - id : String
  - scope : String
  - resourceId : UUID
  - createdAt : Timestamp
}

' ---------------- Interview schema: interview_db ----------------

class Interview {
  - id : UUID
  - applicationId : UUID
  - tenantId : UUID
  - candidateId : UUID
  - scheduledDate : Date
  - startTime : Time
  - durationMinutes : int
  - interviewType : String
  - locationOrUrl : String
  - notes : String
  - status : String
  - candidateSelectedSlotIndex : int
  - createdBy : UUID
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class InterviewParticipant {
  - interviewId : UUID
  - userId : UUID
}

class InterviewTimeSlot {
  - interviewId : UUID
  - slotOrder : int
  - slotDate : Date
  - startTime : Time
  - endTime : Time
}

class InterviewFeedback {
  - id : UUID
  - interviewId : UUID
  - tenantId : UUID
  - reviewerId : UUID
  - score : int
  - feedback : String
  - recommendation : String
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

' ---------------- Offer schema: offer_db ----------------

class Offer {
  - id : UUID
  - applicationId : UUID
  - tenantId : UUID
  - candidateId : UUID
  - proposedSalary : Decimal
  - currency : String
  - startDate : Date
  - expiryDate : Date
  - notes : Text
  - status : String
  - createdBy : UUID
  - respondedAt : Timestamp
  - createdAt : Timestamp
  - updatedAt : Timestamp
}

class Shedlock {
  - name : String
  - lockUntil : Timestamp
  - lockedAt : Timestamp
  - lockedBy : String
}

class OfferAuditLog {
  - id : UUID
  - offerId : UUID
  - tenantId : UUID
  - actorId : UUID
  - action : String
  - oldStatus : String
  - newStatus : String
  - notes : Text
  - createdAt : Timestamp
}

' ---------------- Database-enforced relationships ----------------

' IAM
Tenant "1" o-- "*" User : tenant_id
Tenant "1" o-- "*" Invitation : tenant_id
User "1" o-- "*" RefreshToken : user_id
User "1" o-- "*" Invitation : invited_by
User "1" o-- "*" PasswordResetToken : user_id
User "1" o-- "*" EmailVerificationToken : user_id
User "1" o-- "0..1" CompanyApprovalEmail : user_id

' Candidate
Candidate "1" o-- "*" CandidateEducation : candidate_id
Candidate "1" o-- "*" CandidateExperience : candidate_id
Candidate "1" o-- "*" CandidateSkill : candidate_id
Candidate "1" o-- "*" CandidateCertificate : candidate_id
Candidate "1" o-- "*" CandidateLanguage : candidate_id
Candidate "1" o-- "*" CandidatePortfolioLink : candidate_id
Candidate "1" o-- "*" CandidateCv : candidate_id

' Company
Company "1" o-- "*" CompanyLocation : company_id
Company "1" o-- "*" CompanySocialLink : company_id
Company "1" o-- "*" CompanyImage : company_id

' Job
JobCategory "1" o-- "*" Job : category_id
Job "1" o-- "*" JobSkill : job_id
Job "1" o-- "*" JobTag : job_id
Job "1" o-- "*" JobStatusHistory : job_id

' ATS
PipelineStage "1" o-- "*" Application : current_stage_id
Application "1" o-- "*" ApplicationStageHistory : application_id

' Interview
Interview "1" o-- "*" InterviewParticipant : interview_id
Interview "1" o-- "*" InterviewTimeSlot : interview_id
Interview "1" o-- "*" InterviewFeedback : interview_id

' ---------------- Cross-service logical references ----------------
' These are application-level IDs, not database foreign keys.
Tenant ..> Company : tenantId
User ..> Candidate : userUuid
Tenant ..> Job : tenantId
Company ..> Job : companyId
User ..> Job : recruiterId
Job ..> PipelineStage : jobId
Job ..> Application : jobId
Candidate ..> Application : candidateId
CandidateCv ..> Application : cvId
Application ..> Interview : applicationId
Candidate ..> Interview : candidateId
Application ..> Offer : applicationId
Candidate ..> Offer : candidateId
Tenant ..> Offer : tenantId
User ..> InterviewParticipant : userId
User ..> InterviewFeedback : reviewerId
User ..> Offer : createdBy

@enduml
```

## Table Mapping

| Schema | Tables represented |
|---|---|
| `iam_db` | `tenants`, `users`, `refresh_tokens`, `invitations`, `password_reset_tokens`, `email_verification_tokens`, `audit_logs`, `company_approval_emails` |
| `candidate_db` | `candidates`, `candidate_educations`, `candidate_experiences`, `candidate_skills`, `candidate_certificates`, `candidate_languages`, `candidate_portfolio_links`, `candidate_cvs`, `skills` |
| `company_db` | `companies`, `company_locations`, `company_social_links`, `company_images` |
| `job_db` | `job_categories`, `jobs`, `job_skills`, `job_tags`, `job_status_history`, `audit_logs` |
| `ats_db` | `pipeline_stages`, `applications`, `application_stage_history`, `audit_logs`, `notifications`, `idempotency_keys` |
| `interview_db` | `interviews`, `interview_participants`, `interview_time_slots`, `interview_feedbacks` |
| `offer_db` | `offers`, `shedlock`, `audit_logs` |

## Important Relationship Notes

- Foreign keys are enforced within service-owned schemas for child records such as candidate profile details, company details, job details, ATS stages, interview records, and offer audit records.
- Cross-service references are intentionally not database foreign keys. They are validated by REST calls, internal service clients, or messaging workflows.
- Job IDs, candidate IDs, and CV IDs have different representations across services. The Job service uses numeric IDs, while ATS stores UUID values that encode those identifiers for internal compatibility.
- `interview_participants` is a physical join table for interview-to-user participation.
- `interview_time_slots` is a physical child table for candidate-selectable interview options.
- `audit_logs` exists independently in IAM, Job, ATS, and Offer schemas. They are shown as service-specific classes in the diagram even though the physical table name is reused.

## Source Evidence

- [PostgreSQL initialization](../infra/postgres/init.sh)
- [IAM migrations](../services/iam-service/src/main/resources/db/migration/)
- [Candidate migrations](../services/candidate-service/src/main/resources/db/migration/)
- [Company migrations](../services/company-service/src/main/resources/db/migration/)
- [Job migrations](../services/job-service/src/main/resources/db/migration/)
- [ATS migrations](../services/ats-service/src/main/resources/db/migration/)
- [Interview migrations](../services/interview-service/src/main/resources/db/migration/)
- [Offer migrations](../services/offer-service/src/main/resources/db/migration/)
