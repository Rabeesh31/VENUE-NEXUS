# Sprint 3 Day 8 Rule Freeze

**Version:** 0.1-DRAFT  
**Status:** DRAFT - pending confirmation; no stakeholder sign-off recorded  
**Date:** 17 December 2026  

| Confirmation | PRD/TRD value or default | Current status | Confirmer |
|---|---|---|---|
| Razorpay test key id, secret, and webhook secret | Razorpay test mode, INR, UPI and card; no live keys. Use the fake provider until test credentials are received. | NOT VERIFIED - no test credentials; no real keys stored in the repository. | Rabeesh R |
| Public webhook URL / tunnel | Cloudflare Tunnel or ngrok to the Kong webhook route; token from environment only. | PROPOSED - provider and public URL not confirmed. | Rabeesh R / Rithik |
| Temporal in Docker Compose | Yes; use scheduled job fallback if Temporal is not working by end of Day 9. | DIFFERENCE - Temporal service and separate database are not present in the current Compose file. | Rabeesh R / Rithik |
| Demo departments | Kitchen, Bar, Dessert from Sprint 2 seed data. | DIFFERENCE - current seed contains `KITCHEN`, `BAR`, and `DESSERTS`/`PASTRY`; exact department codes need confirmation. | Kavisharmitha / Rabeesh R |
| Order-view credential lifetime | 120 minutes from `closed_at`. | PROPOSED default - no stakeholder confirmation recorded. | Rabeesh R |
| Refund window | 7 days per tenant/location setting. | PROPOSED default - no stakeholder confirmation recorded. | Rabeesh R |
| Paid session close and terminal state | `CLOSED`, `end_reason=PAID` in Sprint 3 PRD/TRD; current code uses `ENDED_PAID` with reason `PAID`. | OPEN - blocking state-contract mismatch; do not silently select a representation. | Rabeesh R / Steffina |
| Webhook ingress fallback/failover | Spring fallback shares the contract; Kong Rust-primary/Spring-backup failover is proposed. | OPEN - no failover behavior implemented pending health-check/failover confirmation. | Rabeesh R |
| Alert delivery channel | Grafana alerts are specified; delivery channel is not. | PROPOSED default: Grafana-only visibility. | Rabeesh R |

This document records source defaults and repository differences only. It does not approve
the proposed values. Razorpay's official [Checkout integration example](https://razorpay.com/docs/payments/server-integration/nodejs/troubleshooting-faqs#can-i-integrate-razorpay-checkout-with-react-js)
confirms the `checkout.razorpay.com` script URL, but does not confirm the proposed
`frame-src` or `connect-src` hosts. Test-mode browser CSP verification and external
service health checks remain **NOT VERIFIED**.
