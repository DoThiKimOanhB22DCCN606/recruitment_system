# Recruitment Management System

## Quick start (Windows, PowerShell)

Run every command from the repository root (`d:\Project\recruitment_system`) unless a step says
otherwise. Pick the case that matches your situation.

### A. Restart after you stopped the containers (images already built)

Data lives in Docker volumes, so stopping the containers or Docker Desktop does not lose it.
You do **not** need to seed again.

1. Start Docker Desktop and wait until it says it is running.
2. Start the backend:

   ```powershell
   docker compose up -d --no-build
   ```

3. Wait for the backend services to start. AI matching is optional and disabled by default, so
   `rms-ats` and `rms-candidate` can start without the model folder. The backend is ready when this
   command returns job data instead of an error:

   ```powershell
   curl.exe "http://localhost:8080/api/v1/jobs?page=0&size=1"
   ```

   `docker compose ps` should list the regular application containers as `Up` (the services with health checks show
   `healthy`). If one shows `Exited`, start it again with `docker compose up -d --no-build <name>`,
   for example `rms-ats`.

4. Start the frontend in a **second** terminal, and leave it open:

   ```powershell
   cd frontend
   npm run dev
   ```

5. Open http://localhost:5173 and log in, for example as `hr@demo.rms` / `Demo123!`.

### B. First run, or after `docker compose down -v` (empty database)

1. Copy `.env.example` to `.env` and set `JWT_SECRET` (at least 64 characters).
2. Build the backend JARs, then the images. Skip this if the images already exist:

   ```powershell
   mvn -DskipTests package
   docker compose build
   ```

3. Do steps A2–A3 above.
4. Seed the demo data, see [Seeding test data](#seeding-test-data).
5. Install the frontend packages once with `cd frontend; npm install`, then do steps A4–A5.

### C. After pulling or editing code (stack already set up)

The service images contain a JAR built on your machine, so a code change only takes effect after
you build the JAR, rebuild the image and restart that service. The database is kept; no seeding is
needed.

1. Build the changed modules. `-am` also builds `shared/rms-common` when a service depends on it,
   and the unit tests run as part of the build:

   ```powershell
   mvn -q -pl services/candidate-service,services/job-service,services/ats-service -am package
   ```

2. Rebuild and restart the matching containers:

   ```powershell
   docker compose build rms-candidate rms-job rms-ats
   docker compose up -d --no-build rms-candidate rms-job rms-ats
   ```

   This starts the regular services without the AI model. AI ranking and job recommendations require
   the model folder `E9_biencoder_combined`; to opt in, build and start AI explicitly with
   `docker compose --profile ai up -d --build rms-ai-matching`. For other changes, list only what you
   changed. Module folder → container: `services/iam-service` →
   `rms-iam`, `candidate-service` → `rms-candidate`, `job-service` → `rms-job`, `ats-service` →
   `rms-ats`, `company-service` → `rms-company`, `interview-service` → `rms-interview`,
   `offer-service` → `rms-offer`, `gateway/api-gateway` → `rms-gateway`. `services/ai-matching` →
   `rms-ai-matching` needs no Maven step and is optional. A change in `shared/rms-common` means rebuilding every
   service that uses it (iam, candidate, company, job, ats, offer, gateway).

3. Frontend changes need nothing: `npm run dev` reloads automatically. If the page looks old, press
   `Ctrl+F5`. After `git pull`, run `npm install` in `frontend/` if `package.json` changed.

### Checking that everything works

After any of the cases above, a two-minute check in the browser (password `Demo123!` for all):

| Log in as | Open | You should see |
|---|---|---|
| `ai.giang@demo.rms` | **Việc làm** → **Phù hợp với bạn** (`/?tab=goi-y`) | 9 jobs within a second, "Lập trình viên Java (Junior)" first at about 85% |
| same | **Vì sao gợi ý?** on the first card | "Đáp ứng 2/3 kỹ năng yêu cầu", "Nên bổ sung: MySQL"; the section bars are under **Chi tiết kỹ thuật** |
| `hr@demo.rms` | **Quy trình tuyển dụng** of **Junior Java Developer** → **Xếp hạng** → **Vì sao?** | Ranked applicants and the same kind of explanation |

AI ranking and job recommendations are unavailable when the optional AI service is disabled. To use
them, provide `E9_biencoder_combined` in the repository root and start the service with the `ai`
profile; this loads the model and uses additional memory.

The AI service has two optional settings with defaults that suit the demo:
`JOB_EMBEDDING_CACHE_SIZE` (5000 cached job texts) and `JD_MATCH_MIN_SIMILARITY` (0.5, the cut-off
for the "Gần nhất trong JD" line). To change them, add them under `rms-ai-matching` →
`environment` in `docker-compose.yml`.

### Seeding test data

One script builds the whole test world: accounts in every state, four companies, 23 candidate
profiles, 34 jobs, 36 applications, interviews and offers in every status. The backend must be running
(step A3) first. It takes about a minute.

```powershell
.\infra\postgres\seed-full.ps1
```

If PowerShell refuses with "running scripts is disabled on this system", run it this way instead:

```powershell
powershell -ExecutionPolicy Bypass -File .\infra\postgres\seed-full.ps1
```

The script seeds the database, runs 24 consistency checks across services (it stops with `FAIL` lines
if any rule is broken), uploads the CV files and restarts `rms-job` to reindex search.

Every seeded CV is a real PDF built from that candidate's profile (`Giang_Vo_CV.pdf`, and three
versions for `full.cv@`), stored in `infra/minio/cvs/`. The facts (jobs, dates, skills, schools)
come from the database. The extra detail a CV carries (achievements, projects, GPA) comes from
`infra/minio/cv-content.json`. After changing a seeded profile or that file, rebuild the PDFs with
`python infra/minio/generate-cvs.py` (it needs the stack running and Edge or Chrome installed;
it refuses to run if the content no longer fits a profile), then run the seed again.

Run it again whenever you want a clean slate: it **resets** the demo world. Applications, interviews
and offers you created in the four demo companies are removed, and the demo candidates' profiles are
restored. Jobs you created and companies you registered yourself are kept.

All seeded accounts use the password `Demo123!`. See [Manual test data](#manual-test-data) for the
accounts and what to test with each.

### Stopping

```powershell
docker compose stop    # stop the backend, keep all data
```

Stop the frontend with `Ctrl+C` in its terminal. Use `docker compose down -v` only if you want to
wipe the database; afterwards you must seed again (case B).

### Common problems

| Symptom | Fix |
|---|---|
| `ports are not available ... 5432` | A local PostgreSQL uses 5432. The stack publishes PostgreSQL on 5433 by default; set `POSTGRES_HOST_PORT` in `.env` if 5433 is also taken. |
| Login fails with "Không thể đăng nhập lúc này" | The Java services are still starting. Wait and retry, or check `docker compose logs -f rms-iam`. |
| `npm run dev` exits because port 5173 is in use | An old Vite process is still running. Close that terminal, or end the `node` process using the port. |
| ATS board or AI ranking is empty after code changes | Reload the page with `Ctrl+F5`. |
| New backend code has no effect | The image still has the old JAR. Do case C: `mvn ... package` first, then `docker compose build`, then `up -d --no-build`. |
| `mvn` fails with `cannot find symbol ... com.rms.common` | Build with `-am` so `shared/rms-common` is built too. |
| A service keeps restarting | Read its log, for example `docker compose logs --tail 100 rms-ats`. |

## Repository layout

- `services/` contains the independently deployable backend services.
- `gateway/api-gateway/` is the API gateway.
- `shared/rms-common/` contains shared backend DTOs, exceptions, and infrastructure code.
- `frontend/` contains the web client.
- `infra/` and `docker-compose.yml` contain local infrastructure and deployment configuration.

## Backend package conventions

Backend Java packages use the `com.rms.<service>` namespace. Package names describe the role of their contents: `controller`, `service`, `repository`, `entity`, `dto`, `client`, `messaging`, `config`, `exception`, and `scheduler` where applicable. Request and response DTOs may use `dto.request` and `dto.response` subpackages. Database migrations belong in `src/main/resources/db/migration`; tests mirror the production package structure under `src/test/java`.

The Maven parent at the repository root lists every backend module. Each deployable service keeps its own `pom.xml`, `Dockerfile`, configuration, and migrations.

## Requirements

- Docker Engine with Compose v2. Run all commands below from the repository root; `docker compose` must be available as a subcommand, not the legacy `docker-compose` binary.
- Node.js 18 or newer with npm, to serve the web client. Node is not used inside the Compose stack.
- PowerShell 7 or Windows PowerShell, only for the optional demo data step.
- An `.env` file at the repository root. Copy `.env.example` and set `JWT_SECRET` to at least 64 characters. `SMTP_PASSWORD` and `SMTP_FROM` must be valid if you need registration and offer emails to be delivered; every other feature works without them.

The image build expects three inputs to be present, because the Dockerfiles copy them into the build context:

- `E9_biencoder_combined/` at the repository root, the model directory for the AI matching service.
- `infra/minio/cvs/`, the generated CV PDFs that the seed uploads.
- `infra/seaweedfs/start.sh`, the entrypoint for the object storage container.

## Running the stack

This section explains the startup in more detail; for the short version see
[Quick start](#quick-start-windows-powershell). The steps below assume the images are already built and `frontend/node_modules` is already installed.

1. Start every container from the pre-built images without rebuilding:

   ```bash
   docker compose up -d --no-build
   ```

   This starts PostgreSQL, RabbitMQ, Kafka, SeaweedFS, Elasticsearch, the AI matching service, the gateway, and the seven backend services. The compose file declares no dependency ordering for `rms-gateway`, so the gateway may start before the services behind it are ready; this resolves itself once the services are up, and the gateway retries on the next request.

2. Wait for the databases. Each service runs its own Flyway migrations on startup, so the first run takes longer than the rest. Follow the startup of all services:

   ```bash
   docker compose ps
   docker compose logs -f rms-iam rms-job rms-candidate rms-ats
   ```

   Elasticsearch has a 90 second start period, and the AI matching service has a 120 second start period, so `rms-job` and `rms-ats` will not start until those are healthy. Stop following logs with `Ctrl+C`; this does not stop the containers.

   Wait for `Started IamServiceApplication` in the `rms-iam` log before signing in or running the demo seed. The Java services take about 90 seconds to boot, and a login attempted before then fails with "Không thể đăng nhập lúc này".

3. Serve the web client with Vite:

   ```bash
   cd frontend
   npm run dev
   ```

   Vite listens on `http://localhost:5173` and proxies `/api` to the gateway on `http://localhost:8080`. Vite uses a strict port and exits if 5173 is occupied rather than switching ports, so free the port before starting it.

4. Open `http://localhost:5173`. The gateway is also exposed directly on `http://localhost:8080` if you want to call the API without the Vite proxy.

## Verifying the running stack

```bash
docker compose ps
curl http://localhost:8080/actuator/health
curl "http://localhost:8080/api/v1/jobs?page=0&size=5"
curl "http://localhost:8080/api/v1/jobs/search?keyword=java"
```

`/actuator/health` on the gateway only confirms the gateway itself is up; use a public route such as the job listing or search above to confirm it can reach the services behind it. Every other service exposes `/actuator/health` on its internal port. Only two host ports are published, the gateway on `8080` and PostgreSQL on `127.0.0.1:5433` (set `POSTGRES_HOST_PORT` in `.env` to change it; the default avoids clashing with a locally installed PostgreSQL on 5432); the PostgreSQL binding is loopback-only. The remaining services and infrastructure are reachable only on the `rms-network` bridge network.

## Stopping and resetting

```bash
docker compose stop
docker compose down
```

`docker compose down` keeps the named volumes, so data survives a restart. Add `-v` to delete the volumes and start from an empty database:

```bash
docker compose down -v
```

Deleting the volumes forces PostgreSQL to run `infra/postgres/init.sh` again on the next start, which recreates the eight service schemas (`iam_db`, `profile_db`, `candidate_db`, `company_db`, `job_db`, `ats_db`, `interview_db`, `offer_db`) and the `rms_app` and `rms_audit_writer` roles. It also clears the Elasticsearch index, which `rms-job` rebuilds from published and closed jobs on startup.

## Rebuilding after a code change

When a backend module changes, the image must be rebuilt for the copy of the JAR to be updated. The service Dockerfiles copy an already-built JAR from `target/`, so the Maven build has to run before the image build:

```bash
mvn -pl services/job-service -am package
docker compose build rms-job
docker compose up -d --no-build rms-job
```

Replace `services/job-service` and `rms-job` with the module and service you changed. For the AI matching service, drop the Maven step because its Dockerfile installs Python dependencies directly.

Each Java service has a `Dockerfile.dockerignore` next to its Dockerfile, which BuildKit uses instead of the root `.dockerignore`. These files must not exclude `target/`, because the Dockerfiles copy the JAR from there; if they do, the build fails with `lstat /services/<module>/target: no such file or directory`.

The AI matching service's `requirements.txt` pins `sentence-transformers` and `transformers` to the versions the bundled `E9_biencoder_combined` model was exported with. If you replace the model, update both pins to match its `config_sentence_transformers.json`, otherwise `/candidate/recommendations` fails with HTTP 500.

## Local frontend development

The Compose stack runs backend services and infrastructure; it does not build or serve the frontend.
Run `npm run dev` from `frontend/` to serve the UI with Vite. Vite uses port 5173 and fails if that
port is occupied rather than silently switching to another port. If `node_modules` is missing, run `npm install` from `frontend/` first.

## Manual test data

`.\infra\postgres\seed-full.ps1` (see [Seeding test data](#seeding-test-data)) builds one connected
world: every candidate's profile, CVs, applications, interviews and offers belong together, and so do
every company's users, jobs and pipelines. Fixtures are separate from Flyway migrations and never run
in production. The seed also resets the built-in administrator to `sysadmin@rms.local` / `Demo123!`.
All dates are relative to the day you seed, so "interview in 3 days" stays true. Sending emails (offers,
invitations) still needs valid SMTP settings in `.env`.

### Accounts

All accounts use the password `Demo123!`.

| Account | Role / company | State | Use it to test |
|---|---|---|---|
| `sysadmin@rms.local` | System administrator | Active | Tenants, company registrations, audit log |
| `hr@demo.rms` | HR admin, Hải Đăng Software | Active | Job approval, ATS board, AI ranking, offers, invitations |
| `recruiter@demo.rms` | Recruiter, Hải Đăng Software | Active | Create jobs, move applicants, interviews |
| `recruiter.locked@demo.rms` | Recruiter, Hải Đăng Software | Locked | Login shows "Account is locked" |
| `recruiter.old@demo.rms` | Recruiter, Hải Đăng Software | Deactivated | Login shows "User account is not active" |
| `hr.fintech@demo.rms`, `recruiter.fintech@demo.rms` | Saigon Fintech | Active | Second company: its own pipelines, offers in every status, tenant isolation |
| `hr.mekong@demo.rms`, `recruiter.mekong@demo.rms` | Mekong Digital | Active | Third company: drafts, a job sent back by HR, slot selection |
| `hr.retail@demo.rms` | Hanoi Retail Tech | Tenant suspended | Suspend / activate a tenant (see known gaps) |
| `pending.hr@demo.rms` | Registration for NextWave Digital | Waiting for approval | Sys admin approves or rejects it |
| `rejected.hr@demo.rms` | Registration for Blue Ocean Studio | Rejected | Login explains the rejection; register again with the same email |
| `new.candidate@demo.rms` | Candidate | Email not verified | Login refused until the email is verified |
| `empty.candidate@demo.rms` | Candidate, empty profile, no CV | Active | Fill a profile from scratch; recommendations are empty until a CV is uploaded |
| `full.cv@demo.rms` (Mai Thị Xuân, business analyst) | Candidate, 3 CVs | Active | 4th CV upload is refused (limit 3); deleting the CV used by an application is refused; making the Product Owner CV the default changes the recommendations |
| `otw.expiring@demo.rms` (Châu Hải Yến, UI/UX) | Candidate | Active | "Open to work" ends in 2 days; has an interview slot to pick |
| `candidate@`, `candidate2@`, `candidate3@`, `candidate4@demo.rms` | Candidates Nguyễn Văn An, Lê Thanh Bình, Phạm Linh Chi, Hồ Minh Đức | Active | Candidate journeys below |
| `ai.giang@` … `ai.son@demo.rms` (10), `ai.tam@`, `ai.uyen@`, `ai.vinh@demo.rms` | Candidates | Active | AI ranking, recommendations, more journeys |

Invitations sent by `hr@demo.rms`: open http://localhost:5173/invite/accept?token=demo-invite-pending
to accept a valid invitation (as `new.recruiter@demo.rms`). The tokens `demo-invite-expired` and
`demo-invite-accepted` show the expired and already-used errors.

### Companies and jobs

| Company | Jobs (ids) | Notes |
|---|---|---|
| Hải Đăng Software | 91001–91005, 91101–91106, 91121 | Main pipelines. 91002 waits for approval, 91003 is a draft, 91005 is closed, 91121 is past its deadline (the scheduler closes it a few minutes after `rms-job` starts) |
| Saigon Fintech | 91107–91113, 91122–91124 | 91122 draft, 91123 waits for approval, 91124 closed after hiring |
| Mekong Digital | 91114–91120, 91125–91127 | 91125 draft, 91126 sent back to draft by HR with the note "Bổ sung mức lương…", 91127 waits for approval |
| Hanoi Retail Tech (suspended) | 91128–91129 | One closed job, one draft |

The jobs vary in location (Hồ Chí Minh, Hà Nội, Đà Nẵng, Cần Thơ, Làm việc từ xa), work type, level,
salary and category, so search and filters have something to find. Locations are stored with
diacritics, so search for "Hà Nội", not "Ha Noi". Postings are written the way Vietnamese job boards
write them: English job titles (three are Vietnamese), a Vietnamese description with responsibility
bullets, requirements split into "Bắt buộc" (required) and "Ưu tiên" (nice to have), and each company's
own benefits list. A posting's first requirement line names the core stack, because the AI reads only
the start of the requirements.

### What to test, function by function

| Function | Log in as | What is ready |
|---|---|---|
| **Đăng ký / Đăng nhập** (register / log in) | the accounts above | Each role lands on its home page; locked, deactivated, unverified, pending and rejected accounts each get their own message. Register a new candidate or company from the login page. |
| **Quản lý tài khoản** (accounts) | `sysadmin@rms.local`, `hr@demo.rms` | Sys admin: tenant list (one suspended), suspend/activate, create an HR admin, audit log and export. HR: invite a recruiter; one pending, one expired and one accepted invitation exist. |
| **Đăng ký công ty** (company registration) | `sysadmin@rms.local` | NextWave Digital waits in **company registrations**: approve or reject it. Blue Ocean Studio was rejected. |
| **Quản lý doanh nghiệp** (company) | `hr@`, `hr.fintech@`, `hr.mekong@demo.rms` | Full company profiles with head office, branch and social links. |
| **Quản lý hồ sơ ứng viên** (candidate profile) | any candidate | Complete profiles (education, experience, skills, languages, certificates, portfolio, CVs). Special cases: `empty.candidate@`, `full.cv@`, `otw.expiring@`. |
| **Đăng tin tuyển dụng** (post a job) | `recruiter@demo.rms`, then `hr@demo.rms` | Recruiter creates a job and sends it for approval; HR approves it or sends it back with a reason. 91002 is already waiting for `hr@`; 91123 for `hr.fintech@`; 91127 for `hr.mekong@`. |
| **Quản lý tin tuyển dụng** (manage jobs) | HR accounts; anyone for search | Jobs in every status, the status history of each job, a job sent back to draft (91126), search and filters. |
| **Ứng tuyển** (apply) | candidates | Apply with a CV and cover letter (Giang has not applied to the Java jobs he is recommended); applying twice to the same job is refused; withdraw; "my applications" shows every status. |
| **Quản lý quy trình tuyển dụng** (ATS) | `hr@demo.rms`, `hr.fintech@demo.rms` | Kanban boards with applicants on every stage and their full stage history; move, reject with a reason; AI ranking and "Vì sao?"; notifications for HR and candidates. |
| **Quản lý phỏng vấn** (interviews) | HR/recruiters; candidates for slot selection | 15 interviews: 2 waiting for the candidate to pick a slot, 2 scheduled, 10 completed with feedback (every recommendation: proceed, offer, reject, second opinion), 1 cancelled. All 7 interview types are used. |
| **Quản lý đề nghị nhận việc** (offers) | HR accounts; candidates to answer | One offer in each status: draft, sent, accepted (2), declined, expired, withdrawn. |

### Candidate journeys

Each candidate's data tells one story across services. Good ones to follow end to end:

| Candidate | Story | Try |
|---|---|---|
| Binh (`candidate2@`) | Junior Java Developer (Hải Đăng Software): technical interview done (feedback "offer"), offer **sent**, valid 10 more days. Also rejected after an interview for Senior Java Backend at Saigon Fintech. | Accept or decline the offer. Accepting moves the application to Hired. |
| Chi (`candidate3@`) | Frontend React Developer: interview invitation with 3 time slots to choose from. | Pick a slot; the interview becomes scheduled. |
| Duc (`candidate4@`) | Hired for Junior Java Developer (final interview, offer accepted); rejected for Frontend React Developer. | See both outcomes and the notifications. |
| An (`candidate@`) | In screening for Junior Java Developer; withdrew from Frontend React Developer. | Withdraw from another job. |
| Tam (`ai.tam@`, senior backend) | Demo Tech: interview done, offer being **drafted** by `hr@`. Saigon Fintech: HR interview done, final interview **scheduled** in 5 days. | `hr@` edits and sends the draft offer. |
| Vinh (`ai.vinh@`, data analyst) | Saigon Fintech: **declined** the Data Analyst offer (application rejected); the Data Engineer offer was **withdrawn** by the company, so the application is back on Offered without an active offer. | `hr.fintech@` creates a new offer for Data Engineer. |
| Son (`ai.son@`) | Mobile Developer at Saigon Fintech: offer **expired** without an answer, application rejected with "Thư mời hết hạn mà ứng viên chưa phản hồi." | — |
| Mai (`ai.mai@`) | Hired as Risk Data Scientist (job now closed), offer accepted. | — |
| Xuan (`full.cv@`) | Business Analyst at Saigon Fintech: interview done, the recruiter asked for a second opinion; `hr.fintech@` has not given feedback yet. | Give the missing feedback as `hr.fintech@`. |
| Uyen (`ai.uyen@`) | QA Automation Engineer at Demo Tech: technical interview **scheduled** in 3 days. | Reschedule or cancel it as `recruiter@`. |
| Yen (`otw.expiring@`) | Graphic Designer at Mekong Digital: in-person interview with 3 slots to pick; UI/UX Designer at Demo Tech in screening. | Pick a slot. |
| Nam (`ai.nam@`) | UI/UX Designer at Demo Tech: interview **cancelled** because he was unavailable. | Schedule a new interview. |

### Known gaps found while building the seed

- A suspended tenant's HR admin can still log in, and the tenant's jobs still appear in search.
  Suspending only invalidates tokens issued before the suspension.
- Opening another company's ATS board returns an empty board (HTTP 200) rather than 404. No data
  leaks.

### AI ranking test data

These candidates applied to the two published Hải Đăng Software jobs. Their CVs range from
a strong match to unrelated:

| Email | CV | Applied to |
|---|---|---|
| `ai.giang@demo.rms` | Java Spring Boot developer | Junior Java Developer |
| `ai.hoa@demo.rms` | Kotlin/Java backend developer | Junior Java Developer |
| `ai.khoa@demo.rms` | Fresh graduate, Java | Junior Java Developer |
| `ai.lan@demo.rms` | Node.js backend developer | Both jobs |
| `ai.mai@demo.rms` | Python data engineer | Junior Java Developer |
| `ai.nam@demo.rms` | Graphic designer | Both jobs |
| `ai.oanh@demo.rms` | B2B sales executive | Both jobs |
| `ai.phuc@demo.rms` | Senior React developer | Frontend React Developer |
| `ai.quynh@demo.rms` | Vue.js frontend developer | Frontend React Developer |
| `ai.son@demo.rms` | React Native mobile developer | Frontend React Developer |

To see the ranking:
1. Log in as `hr@demo.rms`.
2. Open **Quản lý tin tuyển dụng** (manage job posts).
3. Click **Quy trình tuyển dụng** (hiring pipeline) on Junior Java Developer or Frontend React Developer.
4. Click **Xếp hạng** (ranking).

Each applicant is scored on the CV they attached to the application, not on their profile. The CV is
parsed when it is uploaded (see [How the AI reads a CV](#how-the-ai-reads-a-cv)).

On Junior Java Developer, Giang and Bình (Java, Spring Boot) rank at the top as "Rất phù hợp" (highly
relevant) at about 76–77%. An (junior Java, 68%), Hoa (Kotlin/Java, 63%) and Khoa (fresh graduate,
58%) follow as "Phù hợp" (relevant). Đức (QA), Lan (Node.js) and Mai (data) are "Phù hợp thấp" (low
relevance) at about 26–44%. The designer and sales CVs rank at the bottom as "Không phù hợp" (not
relevant) at about 19–20%.

On Frontend React Developer, Chi (React) is first at about 65%. Lan (Node.js) comes second at about
56%, which is a known weakness of the model: backend web CVs score close to frontend jobs.

An application whose CV was deleted, or can't be read, is listed last as "Chưa chấm điểm" (not
scored), with the reason. Its "Vì sao?" button is disabled.

Click **Vì sao?** (why?) on a row to see why that applicant got their score. The panel opens with a
one-line summary, such as "Đáp ứng 3/3 kỹ năng yêu cầu · Nhiều kinh nghiệm hơn yêu cầu · Điểm mạnh:
Mục tiêu / Giới thiệu, Kỹ năng", and a short checklist:

- **Kỹ năng yêu cầu** (required skills). A simple rule: the job's skills found in the CV as green chips,
  and the ones not found under "Chưa thấy trong CV" (for a candidate: "Nên bổ sung", with a link to the
  CV page). It searches the whole CV, including the parts the model doesn't read (experience details,
  projects).
- **Kinh nghiệm** (experience). A simple rule: the candidate's years of experience compared with the
  job's level (Junior 0–2 years, Middle 2–5, Senior 5–10, Lead 7+).
- **Phần CV khớp nhất** (best-matching CV parts). The two CV sections that raise the AI score most.

**Chi tiết kỹ thuật** (technical details), folded by default, holds the AI model's breakdown. Each
section of the CV the model reads (title, skills, job titles, degree, summary) is removed in turn and
the score recalculated. The bar shows how many percentage points the score drops without that
section; red bars mean the section lowered the score. Sections past the model's 128-token input limit
are greyed out as "không được xét" (not considered). Under each section:
  - **CV** shows the exact CV text the model read.
  - **Đoạn gần nhất trong tin** (closest passage in the posting) shows the sentence of the job post most
    similar to that section, found with the same model. It's a reference point, not the reason for the
    score, because the model compares the whole CV with the whole posting. Matches below 0.7 similarity
    are tagged "tương đồng yếu" (weak). Below 0.5 no passage is shown rather than forcing a match.
    Passages past the 128-token limit are tagged "nằm ngoài phần được xét".
  - Sections that change the score by less than 2 points are folded into one "ảnh hưởng không đáng kể"
    (negligible effect) line, so noise isn't over-read.

The two rule-based parts never change the score. Good cases to try:

| Job | Candidate | What the explanation shows |
|---|---|---|
| Junior Java Developer | Võ Hoàng Giang | About 77%. All 3 required skills matched; 2.1 years is just above Junior. In the technical details the summary raises the score most (about +11), then skills (about +6). |
| Frontend React Developer | Ngô Gia Phúc | About 38%, "Phù hợp thấp" (low relevance), although every required skill matches. Seniority is above the Middle level (6 years). In the technical details the senior job titles pull the score down by about 12 points and the summary by about 4. |
| Junior Java Developer | Trần Thị Hoa | About 63%. Java and Spring Boot matched, PostgreSQL under "Chưa thấy trong CV"; 3 years is above Junior. Skills raise the score by about 13 points. |
| Junior Java Developer | Lý Kim Oanh | About 19%. No required skill matches and no CV section changes the score by more than 2 points. |

### Job recommendation test data

Jobs 91101–91121 come from three companies (Hải Đăng Software, Saigon Fintech and Mekong Digital)
and cover backend, frontend, mobile, data, QA, DevOps, design, business analysis, marketing and sales.
Three are written in Vietnamese. Job 91121 is already past its expiry date, so it must never appear.
Some candidates in the journeys above have applied to a few of these jobs, so those jobs are left out
of their own lists (for example, Binh no longer sees Senior Java Backend Engineer).

Log in as a candidate, open **Việc làm** in the top bar and switch to the
**Phù hợp với bạn** tab (`/?tab=goi-y`; the old `/candidate/recommendations`
redirects there). How the list is built:

- Each published, unexpired job is scored against the candidate's **default CV** by the same AI model
  as the ATS ranking, so the same CV and job get the same score in both features. Changing the default
  CV on **CV của tôi** changes the list.
- Without a CV, or when the default CV can't be read, the page asks the candidate to upload one.
- Jobs the candidate has already applied to are left out, in any status. A candidate can apply to a
  job only once, so a withdrawn job can't be applied to again either.
- Jobs rated "Không phù hợp" (not relevant) are hidden. The list shows at most 20 jobs, best first.
- If the AI service fails for one job, that job is skipped. If job-service or the AI service is down
  entirely, the page shows a "temporarily unavailable" message instead of an incomplete list.
- The recommendation is based only on the CV. The profile, search history and viewed jobs aren't
  used.
- Jobs are scored in batches of 200 per AI call, and the AI service caches job embeddings
  (`JOB_EMBEDDING_CACHE_SIZE`, default 5000), so the page loads in about 0.1 s with the seeded data.

Each card has two buttons:

- **Vì sao gợi ý?** opens the same kind of explanation recruiters see, worded for the candidate:
  the required skills the CV has, missing skills under "Nên bổ sung" with a link to the CV page,
  whether the years of experience fit the job level, and the CV parts that match best. The section
  breakdown is under "Chi tiết kỹ thuật". The percentage matches the card.
- **Ứng tuyển** opens the usual application dialog. After a successful application the job leaves the
  list.

Examples worth checking (log in, then open "Vì sao gợi ý?" on the first card):

| Candidate | Expected explanation of the top job |
|---|---|
| `ai.giang@demo.rms` | Lập trình viên Java (Junior), about 85%: Java and Spring Boot matched, "Nên bổ sung: MySQL", 2.1 years is just above Junior. Technical details: the summary adds about +8 points, skills about +7 |
| `ai.phuc@demo.rms` | Senior Frontend Engineer (React), about 82%: all 4 skills matched, experience fits (Senior, 6 years). Technical details: the CV title lowers the score by about 3 points |
| `ai.hoa@demo.rms` | Kotlin Backend Developer, about 82%: Kotlin, Spring, MySQL and RabbitMQ matched, experience fits Middle (3 years). Technical details: skills add about +6 points, the summary about +5 |
| `candidate3@demo.rms` | Lập trình viên Frontend React, about 83%: all skills matched, 2.4 years fits Middle. Technical details: skills add about +23 points |

The endpoint is `GET /api/v1/candidate/recommendations/{jobId}/explanation` (candidate role only).
It returns 404 for a job that isn't published, such as the expired job 91121.

What each candidate should see at the top:

| Candidate | Top recommendation |
|---|---|
| `candidate@demo.rms` (junior Java) | Lập trình viên Java (Junior), then Java Spring Boot Developer. Junior Java Developer and Frontend React Developer don't appear because An already applied to them. |
| `candidate3@demo.rms` (React) | Lập trình viên Frontend React |
| `candidate4@demo.rms` (QA) | QA Automation Engineer |
| `ai.hoa@demo.rms` (Kotlin/Java) | Kotlin Backend Developer, then Java Spring Boot Developer and Senior Java Backend Engineer: Hoa's CV lists Java and Spring Boot as well as Kotlin. |
| `ai.mai@demo.rms` (Python data) | Data Engineer, Machine Learning Engineer |
| `ai.nam@demo.rms` (designer) | Graphic Designer |
| `ai.oanh@demo.rms` (sales) | Chuyên viên kinh doanh phần mềm B2B, then only Business Analyst and Digital Marketing Executive as "Phù hợp thấp" (low relevance, about 26–29%) |
| `ai.phuc@demo.rms` (senior React) | Senior Frontend Engineer (React) |
| `ai.quynh@demo.rms` (Vue.js) | Frontend Developer (Vue.js) |

An HR or recruiter account calling the recommendations endpoint gets 403.

The ATS ranking explanation endpoint is
`GET /api/v1/employer/jobs/{jobId}/ats/matches/{applicationId}/explanation` (HR and recruiter roles only).

### How the AI reads a CV

Both AI features read the candidate's CV PDF, never the profile form.

1. **On upload**, candidate-service sends the PDF to the AI service (`POST /internal/cv/parse`). Only
   PDFs are accepted, up to 5 MB. Only the first 5 pages are read.
2. **Readable text is required.** A scanned or image-only PDF, or one whose fonts have no Unicode
   mapping, is rejected with HTTP 422: "Không đọc được nội dung CV…". If the AI service is down,
   the upload is refused with 503 rather than stored without parsed content.
3. **The text is cleaned and rebuilt.**
   - Two-column layouts are read column by column.
   - Section headings are recognised in Vietnamese and English.
   - The name, email, phone, links and dates are removed.
4. **The model reads only the first 128 tokens**, so the sections it reads come first, in this order:
   CV title, skills (at most 8), job titles, degree, summary. A CV without recognisable headings is
   read as one "Nội dung CV" section.
5. **The rest of the CV is kept but not scored**: experience details, projects, certificates and
   languages. The rule-based skill check still searches it.
6. **Years of experience** are computed from the date ranges in the experience section, with
   overlaps merged and "hiện tại / Present" counted up to today.

The parsed result is stored on the CV (`candidate_cvs.parsed_sections`, `parsed_skills`,
`experience_periods`). CVs parsed by an older parser version, including the seeded ones, are parsed
again the first time they are used.

The choices in step 4 were measured with `services/ai-matching/eval/eval_seed.py`; see
[its README](services/ai-matching/eval/README.md).
