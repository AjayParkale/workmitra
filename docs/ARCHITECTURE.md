# Technical architecture

## Selected stack

- **Frontend** uses React, Vite, and CSS with simulated data.
- **Backend** uses Java 21, Spring Boot, and Maven.
- **Database** uses PostgreSQL with Flyway migrations. See the [backend README](../Backend/README.md) for connection settings.
- **Auth** is the next milestone. Spring Security and secure password hashing are planned. The [API contract](API_CONTRACT.md#authentication-decisions) tracks the proposed JWT design and open decisions.
- **AI:** Gemini API called securely from the backend only.
- **Location:** server-controlled location/distance filtering, with a provider integration later.

## Planned connections
```mermaid
flowchart LR
  U[Customer / Worker / Admin] --> FE[React Frontend]
  FE -->|HTTPS JSON REST| API[Spring Boot Controllers]
  API --> S[Services and Business Rules]
  S --> DB[(PostgreSQL)]
  S --> G[Gemini API]
  S --> M[Maps / Geocoding API]
```

## Backend package structure (proposed)
```
Backend/
  src/main/java/.../
    auth/
    user/
    worker/
    skill/
    request/
    booking/
    matching/
    review/
    admin/
    common/
```
Within each feature, organize controllers, services, DTOs, and repositories as needed. Avoid a single enormous controller/service.

## Integration approach
1. Keep current demo UI until equivalent real API calls work.
2. Define exact API input/output in `API_CONTRACT.md` before implementing both sides.
3. Use loading, error, and empty states instead of silently showing mock results for failed API calls.
4. Ensure authorization is checked on each protected endpoint, not only through frontend navigation.

## Not decided yet

Geocoding provider and deployment host remain open. The API contract tracks the authentication lifecycle and error response decisions.
