# Contributing to SettleGrid

## Prerequisites

- **Docker Desktop** (for running PostgreSQL 17, Redis 7, all three Spring Boot services, and containerized Maven builds)
- **Node.js 22+** (or 24) and **npm** for local frontend development & Vitest tests
- Optional: **JDK 21** + **Maven 3.9+** if running backend builds natively outside Docker

## Local Verification Commands

### Backend Checkstyle, Unit Tests & SpotBugs (Containerized Maven)
```powershell
docker run --rm -v "${PWD}\backend:/workspace" -v settlegrid-m2:/root/.m2 -w /workspace `
  maven:3.9.9-eclipse-temurin-21-alpine `
  mvn -B checkstyle:check test spotbugs:check
```

### Frontend Typecheck, Production Build & Vitest
```powershell
cd frontend
npm install
npm run build
npm test
```

### Full Stack Launch
```powershell
Copy-Item .env.example .env
docker compose up -d --build
```
