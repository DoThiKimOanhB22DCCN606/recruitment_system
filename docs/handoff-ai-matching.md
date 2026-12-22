# Handoff: AI ranking explanation and job recommendations

Status as of 2026-12-07, branch `huyen`. **Nothing from this work is committed yet.** The Docker stack is running with all changes deployed.

## 1. Context

- This is a recruitment management system (RMS). The spec is `đồ án miêu tả.md`. The two large thesis reports in the repo root describe *other* systems; ignore them.
- **Architecture.** Spring Boot microservices run behind the gateway on `:8080`:
  - iam
  - candidate (8082)
  - job (8083)
  - ats (8084)
  - company, interview, offer
  - `shared/rms-common`, a shared library
- The AI service is FastAPI, `services/ai-matching/app.py` on `:8090`.
- The frontend is React/Vite/MUI in `frontend/`. It runs with `npm run dev` on `:5173` and is not a container.
- **AI model.** It is the bi-encoder `E9_biencoder_combined`, which reads only the first 128 tokens (`max_seq_length=128`).
  - Cosine similarity is calibrated to level 0–3 using thresholds `[0.6327, 0.7639, 0.8506]`.
  - The percentage is spread over 25-point bands: L0 = Not Relevant, L1 = Low, L2 = Relevant, L3 = High.
- **ATS job IDs.** ATS stores job IDs as `new UUID(0L, jobId)`, so the numeric ID is the **hex** last group. The frontend helper is `toAtsJobId` in `frontend/src/api/atsApi.js`, which uses `BigInt(...).toString(16)`.

## 2. What was built (all working and verified end to end through the API)

### A. "Vì sao?" (Why?) explanation in the employer AI ranking
`GET /api/v1/employer/jobs/{jobId}/ats/matches/{applicationId}/explanation` (HR/recruiter only)

- **Section contributions.** For each profile section, contribution = `pct(full) − pct(without section)`, a leave-one-out difference in calibrated percentage points. The value can be negative.
  - Sections beyond the 128-token window are flagged `truncated` and get contribution 0.
  - Sections only partly inside the window are flagged `partiallyRead`.
- **Closest JD piece per section.** The job text is split into sentences and compared by cosine similarity.
  - Matches below `JD_MATCH_MIN_SIMILARITY=0.5` (env) are not shown.
  - The UI tags matches below 0.7 as "tương đồng yếu" (weak similarity).
- **Rule-based signals** (shown separately, they never change the score):
  - Skill overlap (matched, missing, extra), normalised for case and punctuation.
  - Seniority fit: INTERN 0–1, JUNIOR 0–2, MID 2–5, SENIOR 5–10, LEAD 7+ years.
- **Data flow:** ATS calls:
  1. job-service `/internal/jobs/{id}/matching-details`
  2. candidate-service `/internal/cvs/{cvId}/matching-profile` (the CV attached to the application; parsed from
     the PDF by AI `POST /internal/cv/parse`, only `scored` sections are sent to the model)
  3. AI `POST /internal/explain`
- **UI:**
  - `frontend/src/components/ats/MatchExplanation.jsx` is shared. It takes an `audience="recruiter"|"candidate"` prop that changes the wording.
  - `AiRankingPanel.jsx` has the toggle.
  - Sections with |contribution| < 2 are folded away.

### B. Job recommendations for candidates (Phases 1–4 of the plan)
`GET /api/v1/candidate/recommendations` (candidate only; HR gets 403)

- **Phases 1–2: correctness.**
  - Recommendations are based on the profile only.
  - Applied jobs are excluded, in any status, because ATS allows one application per job.
  - Expired jobs and L0 jobs are skipped.
  - At most 20 jobs are returned.
  - If job-service is down, or every AI batch fails, the endpoint returns 503. A single failed batch is skipped.
  - ATS gained `/internal/candidates/{id}/applied-job-ids`.
- **Phase 3: speed.**
  - New AI endpoint `POST /internal/match-batch` takes `{candidateText, jobs:[{id,text}]}` (at most 1000 jobs). It uses an LRU cache of job embeddings (`JOB_EMBEDDING_CACHE_SIZE`, default 5000).
  - Candidate-service sends 200 jobs per call (`MATCH_BATCH_SIZE`).
  - Job-service `publishedJobsForMatching` pages through all published jobs, newest first: 500 per page, cap 10,000. The old cap of 100 is gone.
  - Latency went from 1.2–1.8 s to about 0.1 s.
- **Phase 4: candidate-facing explanation and apply.**
  - New endpoint: `GET /api/v1/candidate/recommendations/{jobId}/explanation`.
    - Only PUBLISHED jobs can be explained; any other job returns 404. AI failure returns 503. An empty profile returns 400/422.
    - It reuses AI `/internal/explain`.
  - The skill and seniority rules moved to `shared/rms-common/src/main/java/com/rms/common/matching/MatchExplanationRules.java`, with their test. ATS now depends on rms-common.
  - `frontend/src/components/job/JobRecommendations.jsx`, shown as the candidate-only **Phù hợp với bạn** tab of the "Việc làm" page (`JobSearchPage.jsx`, `/?tab=goi-y`; `/candidate/recommendations` redirects there, and the separate nav item is gone). Each card has a **Vì sao gợi ý?** collapse, fetched lazily and cached by react-query. It also has an **Ứng tuyển** button that opens the existing `ApplyModal`; the applied job is hidden immediately and the list is refetched.

## 3. Key files touched

| Area | Files |
|---|---|
| AI | `services/ai-matching/app.py`, `services/ai-matching/test_app.py` (fake model, 12 tests) |
| candidate-service | `service/impl/CandidateServiceImpl.java` (`matchingSections`, `getMatchingProfile`, `experienceYears`, `recommendations`, `explainRecommendation`), `client/AtsServiceClient.java`, `controller/CandidateController.java`, `controller/InternalCandidateController.java`, `dto/response/MatchingProfileResponse.java`, `exception/GlobalExceptionHandler.java` (AccessDenied → 403) |
| job-service | `controller/InternalJobController.java` (`MatchingDetails` + experienceLevel, status), `service/impl/JobServiceImpl.java` |
| ats-service | `client/InternalServiceClient.java`, `service/ApplicationService.java` (`explainMatch`, `candidateAppliedJobIds`), `ApplicationRepository`, `ApplicationController`, `InternalApplicationController`, `pom.xml` (+rms-common) |
| shared | `shared/rms-common/pom.xml` (+spring-boot-starter-test), `matching/MatchExplanationRules.java` and its test |
| frontend | `api/atsApi.js`, `api/candidateApi.js`, `components/ats/MatchExplanation.jsx`, `components/ats/AiRankingPanel.jsx`, `components/job/JobRecommendations.jsx`, `pages/job/JobSearchPage.jsx`, `App.jsx`, `components/common/Layout.jsx` |
| seed | `infra/postgres/seed-full.sql`, `seed-full.ps1`, `verify-seed.sql`, `infra/minio/generate-cvs.py`, `cv-content.json`, `cvs/` |
| docs | `README.md` (quick start, seeding, "AI ranking test data", "Job recommendation test data") |

## 4. Build, deploy, test

```powershell
# backend: build + unit tests (the tests run inside package)
mvn -q -pl shared/rms-common,services/candidate-service,services/ats-service,services/job-service -am package
# Dockerfiles copy the prebuilt jar, so always run mvn package before docker build
docker compose build rms-ai-matching rms-job rms-candidate rms-ats
docker compose up -d --no-build rms-ai-matching rms-job rms-candidate rms-ats
# frontend
cd frontend; npm run build      # or: npm run dev  (http://localhost:5173)
# AI tests
cd services/ai-matching; python -m pytest test_app.py
```

- **Current test counts:** rms-common 4, candidate 31, ats 32, job 26, AI 12. All pass.
- To count Maven tests, parse `target/surefire-reports/*.xml`.
- The Lombok errors the IDE shows are noise.
- **Seeding:** one script, `infra/postgres/seed-full.ps1`. It replaced the three older seed scripts. It runs `seed-full.sql`, then `verify-seed.sql` (24 cross-service consistency checks), uploads the CVs and restarts rms-job. Each seeded CV is a real PDF in `infra/minio/cvs/`, built by `infra/minio/generate-cvs.py` from the profile in the database plus `infra/minio/cv-content.json`; regenerate after changing seeded profiles. Re-running it resets the demo world. Use `powershell -ExecutionPolicy Bypass -File ...` if script execution is blocked.
- **Accounts.** All use the password `Demo123!`. The full table, with each account's state and what to test with it, is in README "Manual test data".
  - HR: `hr@demo.rms`, `hr.fintech@demo.rms`, `hr.mekong@demo.rms`
  - Candidates: `candidate@`, `candidate2-4@`, `ai.*@demo.rms`, plus special-state accounts (`full.cv@`, `empty.candidate@`, `otw.expiring@`, `new.candidate@`)
- **Data IDs:**
  - Jobs 91001 and 91004 are used for ATS ranking. The README scores were re-measured on 2026-12-20 after the seed content was rewritten in Vietnamese (job descriptions, company profiles, candidate names). Re-measure after changing a job's title, skills or first requirement line, or a CV in `infra/minio/cv-content.json`.
  - Jobs 91101–91121 are the recommendation jobs. 91121 is expired and must never appear.
- **E2E script** (latency, top results, explanations, 403/404 checks): `C:\Users\Admin\AppData\Local\Temp\claude\s\909529161950\scratchpad\recs_e2e.ps1`. It lives in the scratchpad and may have been cleaned up.
- **PowerShell 5.1 pitfalls in scripts:**
  - It decodes UTF-8 as Latin-1. Use `Invoke-WebRequest` plus `[Text.Encoding]::UTF8.GetString(...RawContentStream.ToArray())`.
  - It wraps arrays. Use `ForEach-Object { $_ }`.

## 5. Verified results (expected top recommendation and explanation)

| Candidate | Top job | Explanation highlights |
|---|---|---|
| ai.giang | Lập trình viên Java (Junior) 84.51% | summary +7.9, skills +7.1, Java and Spring Boot matched, missing MySQL, seniority ABOVE (2.1 yrs) |
| ai.phuc | Senior Frontend Engineer (React) 81.73% | headline −3.0, all 4 skills matched, FIT (6.1 yrs) |
| ai.hoa | Kotlin Backend Developer 81.94% | skills +6.1, summary +4.7, all 4 skills matched, FIT (3.1 yrs) |
| candidate3 | Lập trình viên Frontend React 83.16% | skills +22.8, all matched, FIT (2.4 yrs) |

ATS ranking, measured the same day: Junior Java Developer (91001) Giang 77.2, Bình 76.3, An 68.0, Hoa 62.7,
Khoa 58.2, Đức 43.9, Lan 35.7, Mai 26.4, Nam 19.9, Oanh 18.7. Frontend React Developer (91004) Chi 65.0,
Lan 55.7, Quỳnh 49.0, Sơn 41.4, Phúc 37.7, then Nam, Đức, An and Oanh at 15–23.

The percentage shown in the list and in the explanation is always identical.

## 6. Open items / next steps

1. **Manual browser check of Phase 4 is pending.** The user is testing now: the "Vì sao gợi ý?" and "Ứng tuyển" buttons in the "Phù hợp với bạn" tab of "Việc làm" (`/?tab=goi-y`). Applying can't be undone; to reset, re-run the seed scripts.
2. **Commit** the work when the user asks.
   - The git status also shows unrelated changes from the user: `.dockerignore`, `docker-compose.yml`, `frontend/Dockerfile`, a deleted `frontend/nginx.conf`, and `frontend/node_modules/.vite` churn. Don't commit `node_modules`.
   - The main branch is `giang`.
3. **Phase 5, evaluation. Not started, and the user hasn't asked for it yet.**
   - There is no dataset, so the plan is a hand-labelled benchmark of about 12 candidates × 25 jobs.
   - Metrics: NDCG@5/10, P@5, MRR, Recall@10.
   - Baselines: skill overlap, TF-IDF/BM25, and the untuned base model.
4. **Known limitation.** The model reads only 128 tokens, so long summaries and descriptions are often "không được đọc" (not read). This is by design and is surfaced in the UI.

## 7. Working conventions with this user

- Replies are short. When asked to evaluate something, the user expects a recommendation rather than a survey of options.
- UI text is Vietnamese.
- For plans, the user chooses phases explicitly (for example "start with phase 3 and 4"). Don't start a phase that hasn't been asked for.
- The user tests manually in the browser and appreciates step-by-step test instructions with expected results.
