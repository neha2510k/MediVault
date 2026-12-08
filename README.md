# MediVault — AI-Powered Privacy-Preserving Medical History Black Box

> Final-Year Computer Science Project | Full-Stack Secure Medical Records System

---

## 🏗️ Architecture

```
React (Port 5173)  ←→  Spring Boot (Port 8080)  ←→  MySQL (Port 3306)
                              ↕
                   Python FastAPI (Port 8000)
```

---

## 🚀 Quick Start

### Prerequisites
- Java 17+ and Maven 3.9+
- Node.js 18+ and npm
- MySQL 8.x running locally
- Python 3.11+ and pip

### Step 1: Database Setup
```bash
# Log into MySQL and run the schema
mysql -u root -p < database/schema.sql
```

### Step 2: Backend Setup
```bash
cd backend

# Edit application.properties:
# - Set spring.datasource.password to your MySQL root password

# First run (creates tables):
# spring.jpa.hibernate.ddl-auto=create

# Subsequent runs:
# spring.jpa.hibernate.ddl-auto=update

mvn spring-boot:run
# Server starts at http://localhost:8080
```

### Step 3: Frontend Setup
```bash
cd frontend
npm install
npm run dev
# App at http://localhost:5173
```

### Step 4: AI Service Setup
```bash
cd ai-service
pip install -r requirements.txt
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
# AI API at http://localhost:8000
```

---

## 🔑 Key Security Features

| Feature | Implementation |
|---------|---------------|
| Authentication | JWT (HS256, 24h expiry) |
| Password Storage | BCrypt (10 rounds) |
| Record Encryption | AES-256-GCM per-record IV |
| Audit Log Integrity | SHA-256 hash chaining |
| Consent Control | Fine-grained, time-limited |
| Emergency Access | Dual-admin break-glass approval |

---

## 📚 API Endpoints

| Method | Path | Access | Description |
|--------|------|--------|-------------|
| POST | `/api/auth/register` | Public | Register new user |
| POST | `/api/auth/login` | Public | Login, get JWT |
| POST | `/api/patient/records` | PATIENT | Upload record (encrypted) |
| GET | `/api/patient/records` | PATIENT | View my records (decrypted) |
| POST | `/api/consent/grant` | PATIENT | Grant doctor access |
| DELETE | `/api/consent/{id}` | PATIENT | Revoke consent |
| GET | `/api/doctor/records/{patientId}/{category}` | DOCTOR | Consent-gated access |
| GET | `/api/audit/logs` | ADMIN | Paginated audit log |
| GET | `/api/audit/verify` | ADMIN | Verify hash chain |
| POST | `/api/admin/break-glass/request` | ADMIN | Request emergency access |
| POST | `/api/admin/break-glass/{id}/approve` | ADMIN | Second admin approval |

---

## 🎓 Viva Talking Points

1. **AES-256-GCM**: Authenticated encryption — provides BOTH confidentiality and integrity. GCM mode prevents padding oracle attacks. Unique IV per record prevents pattern analysis.

2. **JWT Stateless Auth**: Token contains claims (userId, role). Server verifies signature without DB lookup. Roles enforced at URL level (SecurityConfig) and method level (@PreAuthorize).

3. **Hash-Chained Audit Log**: SHA-256(id|timestamp|actor|action|previousHash) links entries. Any deletion/modification breaks the chain. First entry uses "GENESIS" as seed.

4. **Break-Glass Protocol**: Named after physical emergency procedure. Dual-admin "two-person rule" prevents single-admin abuse. 1-hour access window. All events flagged isBreakGlass=true in audit log.

5. **Fine-Grained Consent**: Category-level (not patient-level) authorization. Time-windowed access. Revocable anytime. Every check is logged regardless of outcome.
