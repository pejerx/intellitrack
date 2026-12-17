# IntelliTrack

**Capstone Submission Tracking System**

IntelliTrack is a web application for running capstone courses. Coordinators import classlists, set up subjects, sections, groups and advisers, and publish requirements with deadlines. Students submit project links, advisers monitor their groups, and coordinators track progress, export reports to Google Sheets and review AI-generated summaries.

| Service | URL |
| --- | --- |
| Web application | [intellitrack-gm76.vercel.app](https://intellitrack-gm76.vercel.app) |
| API | [intellitrack-backend-u0ar.onrender.com](https://intellitrack-backend-u0ar.onrender.com) |

The API runs on Render's free plan and sleeps when idle, so the first request after a quiet period can take up to a minute.

## Features

### Academic setup
- Create subjects with any valid code, such as `IT332` or `CS101`. Codes that are one character away from a capstone code (for example `IT322`) are rejected as likely typos.
- Create sections and assign each one an academic term in the form `YYYY-YYYY / 1` or `YYYY-YYYY / 2`.
- Resolve sections and groups that have no term. A preview lists every connected section and group before the term is assigned. A term cannot be changed after it is set.
- Finish a semester to make it read-only, and reopen it from semester history if needed.

### Classlists, students and groups
- Import classlists from an Excel workbook or a Google Sheet. Both use the same validation.
- Imported students appear in sections, groups and reports before they sign in. Their enrollment links to their account the first time they sign in with Google.
- Create groups and add members from the same subject and term. Move students between groups in one step; their submission history is kept.
- Assign an adviser to a group directly from the groups table.

### Requirements and submissions
- Publish requirements with deadlines per subject and term. A live countdown shows the time remaining.
- Students submit Google Docs, repository or website links. Later submissions replace the link, but the first submission time decides whether it was on time or late.
- The tracking dashboard shows on-time, late, overdue, due-today and awaiting counts by student, group, section and requirement.

### Google integrations
- **Sign-in:** students sign in with Google. Advisers, coordinators and administrators sign in through the staff portal.
- **Calendar:** every role can sync its applicable deadlines to an "IntelliTrack Deadlines" calendar in Google Calendar.
- **Sheets reports:** coordinators export tracking data to one spreadsheet per semester, named like `2627-1st Semester`, in the connected coordinator's Google Drive.
  - Each subject has its own tab, named after its subject code, holding every section and every enrolled student of that subject.
  - Shared `Groups` and `Summary` tabs hold each subject's group progress and AI explanation.
  - Repeated exports reuse the same file and tab instead of creating copies.
- **Classlist import:** coordinators can pick a Google Sheet from their Drive to import.

### Notifications and AI
- In-app notifications for new or changed requirements and for group and adviser changes. Deadline reminder emails are optional and sent from a designated Gmail account.
- AI summaries (Google Gemini) explain tracking data without reading submitted documents.

All deadlines and displayed times use Philippine time (Asia/Manila).

## Roles

| Role | Main responsibilities |
| --- | --- |
| Coordinator | Import classlists; manage subjects, sections, terms, groups, advisers, requirements and deadlines; review analytics; export reports. |
| Adviser | Monitor assigned groups and their submissions. |
| Student | View requirements and deadlines, submit project links and review submission history. |
| Administrator | Manage user accounts and review system configuration and usage. |

## Technology

| Area | Technology |
| --- | --- |
| Frontend | React 18, React Router 6, Recharts (Create React App) |
| Backend | Java 21, Spring Boot 3.2, Spring Data JPA, Spring Security, JWT |
| Database | PostgreSQL on Supabase in production; MySQL by default for local development |
| Hosting | Vercel (frontend), Render with Docker (API) |
| Google | OAuth 2.0 sign-in, Calendar, Drive, Sheets, Gmail (deadline email sender) |
| AI | Google Gemini |

## Run locally

### Requirements
- Java 21 or later. Maven is not required, because the repository includes the Maven wrapper.
- Node.js 18 or later, and npm
- MySQL 8, or a PostgreSQL database

### 1. Get the source

```bash
git clone https://github.com/pejerx/intellitrack.git
cd intellitrack
```

### 2. Configure and start the backend

The backend reads settings from environment variables and from `Backend/.env`. The default profile is `mysql`, using `jdbc:mysql://localhost:3307/intellitrack5`. Point it at your own database:

```dotenv
MYSQL_URL=jdbc:mysql://localhost:3307/intellitrack5?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
MYSQL_USER=root
MYSQL_PASSWORD=your-local-password
JWT_SECRET=any-long-random-string-for-local-use
```

To use PostgreSQL instead, set `SPRING_PROFILES_ACTIVE=prod` with `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`.

Start the API from the `Backend` folder:

```bash
./mvnw spring-boot:run      # macOS / Linux / Git Bash
mvnw.cmd spring-boot:run    # Windows Command Prompt or PowerShell
```

The API listens on `http://localhost:8080` unless `PORT` or `SERVER_PORT` is set.

### 3. Configure and start the frontend

In a second terminal:

```bash
cd Frontend
npm ci
npm start
```

The app opens at `http://localhost:3000` and calls `http://localhost:8080` by default. To use another API, set `REACT_APP_API_BASE_URL` in `Frontend/.env.local`.

Google sign-in, Calendar, Sheets and AI summaries only work after their credentials are configured (see below). Do not point local development at the production database.

## Configuration

Set these as environment variables on the host, or in `Backend/.env` locally. Never commit real values.

| Purpose | Variables |
| --- | --- |
| Database | `SPRING_PROFILES_ACTIVE`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` (local MySQL: `MYSQL_URL`, `MYSQL_USER`, `MYSQL_PASSWORD`) |
| Security | `JWT_SECRET`, `JWT_EXPIRATION`, `APP_CORS_ALLOWED_ORIGINS`, `APP_FRONTEND_BASE_URL`, `APP_ALLOWED_EMAIL_DOMAINS` |
| Google sign-in | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI` |
| Google Calendar, Sheets and imports | `GOOGLE_WORKSPACE_REDIRECT_URI`, `GOOGLE_TOKEN_ENCRYPTION_KEY` (Base64 of exactly 32 random bytes), `GOOGLE_REPORTS_OWNER_EMAIL` (optional: only this Google account may hold reports) |
| Deadline emails | `GOOGLE_DEADLINE_SENDER_EMAIL`, `DEADLINE_AUTOMATION_ENABLED`, `DEADLINE_AUTOMATION_TRIGGER_SECRET`, `CALENDAR_AUTOMATION_ENABLED` |
| AI summaries | `AI_API_KEY`, `AI_API_URL`, `AI_MODEL` |
| Analytics export (service account) | `GOOGLE_SERVICE_ACCOUNT_JSON`, `GOOGLE_DRIVE_FOLDER_NAME` |
| Email and storage | `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` |

### Google Cloud setup
1. In Google Cloud Console, enable the Google Calendar, Google Drive, Google Sheets and Gmail APIs.
2. Create an OAuth client of type **Web application** with these authorized redirect URIs:
   - `<API URL>/login/oauth2/code/google` (sign-in, used for `GOOGLE_REDIRECT_URI`)
   - `<API URL>/api/google/callback` (Calendar, Sheets and imports, used for `GOOGLE_WORKSPACE_REDIRECT_URI`)
3. On the OAuth consent screen, add the scopes the app requests:
   - `openid` and `email`
   - `calendar.app.created`
   - `drive.file`
   - `spreadsheets.readonly`
   - `drive.metadata.readonly`
   - `gmail.send` (deadline email sender only)

   While the app is in testing mode, add each user as a test user.

## Deployment

| Part | Where | How it deploys |
| --- | --- | --- |
| Frontend | Vercel, project root `Frontend` ([vercel.json](Frontend/vercel.json)) | Automatically on every push to `main` |
| API | Render, Docker, Singapore region ([render.yaml](render.yaml)) | Automatic deploys are off. After pushing to `main`, use **Manual Deploy → Deploy latest commit**. |
| Database | Supabase PostgreSQL through the session pooler | Schema updates are applied by the API on startup |

Feature branches, such as `changes_version_2`, are not deployed until they are merged into `main`.

## Project structure

```text
Backend/     Spring Boot API: controllers, services, persistence, Google and AI integrations, tests
Frontend/    React application: role workspaces, pages, components, tests
docs/        Release, QA, deadline automation and implementation notes; SQL migrations
render.yaml  Render service definition for the API
```

## Tests

```bash
# Backend (from Backend/) - uses an in-memory H2 database
./mvnw test

# Frontend (from Frontend/)
npm test                                  # interactive watch mode
CI=true npx react-scripts test --watchAll=false   # single run
```

## Keeping secrets out of Git

- `Backend/.env`, `Backend/src/main/resources/application.properties` and `application-mysql.properties` contain local secrets. Do not commit them.
- Uploaded files (`uploads/`) are ignored and must not be committed.
- If GitHub blocks a push because of a detected secret, remove the secret from the commit and rotate it. Do not use the "allow secret" link.

## Documentation

- [Production release guide](docs/PRODUCTION_RELEASE.md)
- [Production QA plan](docs/PRODUCTION_QA_PLAN.md)
- [Deadline automation](docs/DEADLINE_AUTOMATION.md)
- [Implementation handoff](docs/TRACKING_HANDOFF.md)
- [Backend setup](Backend/README.md)
