$ErrorActionPreference = 'Continue'

Write-Host "=== 1. Kong rate-limit check (POST /api/v1/public/qr/resolve -> 429 after 30/min) ==="
$got429 = $false
for ($i = 1; $i -le 32; $i++) {
  try {
    Invoke-WebRequest -Uri "http://127.0.0.1:8000/api/v1/public/qr/resolve" -Method Post -ContentType "application/json" -Body '{"qrToken":"rate-check"}' -UseBasicParsing | Out-Null
  } catch {
    if ($_.Exception.Response.StatusCode.value__ -eq 429) {
      $got429 = $true
      Write-Host "KONG_429=PASS (hit on request #$i)"
      break
    }
  }
}
if (-not $got429) { Write-Host "KONG_429=NOT_REACHED (is Kong running on :8000?)" }

Write-Host "=== 2. Keycloak realm discovery ==="
try {
  $kc = Invoke-RestMethod -Uri "http://127.0.0.1:8081/realms/venue-nexus/.well-known/openid-configuration"
  Write-Host "KEYCLOAK_REALM=PASS ($($kc.issuer))"
} catch {
  Write-Host "KEYCLOAK_REALM=DOWN"
}

Write-Host "=== 3. Redpanda readiness ==="
try {
  $rp = Invoke-WebRequest -Uri "http://127.0.0.1:9644/v1/status/ready" -UseBasicParsing
  Write-Host "REDPANDA_READY=PASS ($($rp.StatusCode))"
} catch {
  Write-Host "REDPANDA_READY=DOWN"
}

Write-Host "=== 4. Prometheus & Grafana & Loki ==="
foreach ($svc in @(
  @{ Name = "PROMETHEUS"; Url = "http://127.0.0.1:9090/-/ready" },
  @{ Name = "GRAFANA"; Url = "http://127.0.0.1:3001/api/health" },
  @{ Name = "LOKI"; Url = "http://127.0.0.1:3100/ready" }
)) {
  try {
    $r = Invoke-WebRequest -Uri $svc.Url -UseBasicParsing
    Write-Host "$($svc.Name)=PASS ($($r.StatusCode))"
  } catch {
    Write-Host "$($svc.Name)=DOWN"
  }
}
