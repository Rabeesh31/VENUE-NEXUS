# Keycloak Demo Tenants, Venues & Staff Users (`realm-venue-nexus.json`)

Dev-only fixed UUIDs and accounts imported into realm `venue-nexus`.

---

## 1. Fixed Tenant & Venue UUIDs

| Entity | Name | Fixed UUID |
|---|---|---|
| Tenant A | Café Aroma Group | `11111111-1111-1111-1111-111111111111` |
| Venue A1 (Location) | Café Aroma Indiranagar | `aaaa1111-1111-1111-1111-111111111111` |
| Venue A2 (Location) | Café Aroma Koramangala | `aaaa2222-2222-2222-2222-222222222222` |
| Tenant B | Bistro Verde Group | `22222222-2222-2222-2222-222222222222` |
| Venue B1 (Location) | Bistro Verde Bandra | `bbbb1111-1111-1111-1111-111111111111` |
| Venue B2 (Location) | Bistro Verde Powai | `bbbb2222-2222-2222-2222-222222222222` |

---

## 2. Demo Staff Users

| Email / Username | User UUID (`sub`) | Role | `tenant_id` | `venue_ids` |
|---|---|---|---|---|
| `platform.admin@example.test` | `10000000-0000-0000-0000-000000000001` | `PLATFORM_ADMIN` | *(none)* | *(none)* |
| `tenant-a.admin@example.test` | `10000000-0000-0000-0000-000000000101` | `TENANT_ADMIN` | `11111111-1111-1111-1111-111111111111` | *(all venues of Tenant A)* |
| `tenant-a.manager@example.test` | `10000000-0000-0000-0000-000000000102` | `VENUE_MANAGER` | `11111111-1111-1111-1111-111111111111` | `["aaaa1111-1111-1111-1111-111111111111"]` |
| `tenant-a.staff@example.test` | `10000000-0000-0000-0000-000000000103` | `STAFF` | `11111111-1111-1111-1111-111111111111` | `["aaaa1111-1111-1111-1111-111111111111"]` |
| `tenant-b.admin@example.test` | `10000000-0000-0000-0000-000000000201` | `TENANT_ADMIN` | `22222222-2222-2222-2222-222222222222` | *(all venues of Tenant B)* |
| `tenant-b.manager@example.test` | `10000000-0000-0000-0000-000000000202` | `VENUE_MANAGER` | `22222222-2222-2222-2222-222222222222` | `["bbbb1111-1111-1111-1111-111111111111"]` |
| `tenant-b.staff@example.test` | `10000000-0000-0000-0000-000000000203` | `STAFF` | `22222222-2222-2222-2222-222222222222` | `["bbbb1111-1111-1111-1111-111111111111"]` |

---

## 3. Password Handling (Dev Only)

- `realm-venue-nexus.json` contains **no real passwords**; each user uses the placeholder `${DEMO_USER_PASSWORD}` marked `"temporary": true`.
- Because Keycloak's `--import-realm` treats JSON string values literally (it does not expand `${DEMO_USER_PASSWORD}` from container environment variables), set local dev passwords after container startup using `kcadm.sh` and your `.env` `DEMO_USER_PASSWORD` value (or substitute the placeholder locally without committing it):

```bash
docker exec -it venuenexus-p3-keycloak /opt/keycloak/bin/kcadm.sh config credentials \
  --server http://localhost:8080 --realm master --user "$KEYCLOAK_ADMIN" --password "$KEYCLOAK_ADMIN_PASSWORD"

for u in platform.admin@example.test tenant-a.admin@example.test tenant-a.manager@example.test \
         tenant-a.staff@example.test tenant-b.admin@example.test tenant-b.manager@example.test tenant-b.staff@example.test; do
  docker exec -it venuenexus-p3-keycloak /opt/keycloak/bin/kcadm.sh set-password \
    -r venue-nexus --username "$u" --new-password "$DEMO_USER_PASSWORD" --temporary
done
```

---

## 4. OIDC Clients & Token Claims

- `staff-mobile`: public client, standard flow, PKCE `S256`, redirect `com.venuenexus.staff://callback/*`, refresh token rotation enabled (`revokeRefreshToken: true`, `refreshTokenMaxReuse: 0`).
- `staff-web`: public client (Assumption A4), standard flow, PKCE `S256`, redirect `http://localhost:5173/*`, refresh token rotation enabled.
- Protocol mappers (`venue-nexus-claims`):
  - `tenant_id` -> `tenant_id` (String)
  - `venue_ids` -> `venue_ids` (JSON array)
  - Realm roles -> top-level `roles` (JSON array)
