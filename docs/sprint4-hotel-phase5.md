# Sprint 4 • Hotel actions and events for Monisha

The Phase 4 module runs without the automation engine. Phase 5 can inject the following Spring services from com.venuenexus.hotel.service. They are internal methods, with no new HTTP endpoints.

## Automation actions

Build Hotel.Scope from the trusted event tenantId and venueId. Set the transaction-local tenant context before calling a service. Use requestId from the event. An order ID or a ticket ID cannot stand in for a request ID.

| Rule action | Spring service call | Behaviour |
| --- | --- | --- |
| SET_PRIORITY | RequestWorkflowService.raisePriority(scope, requestId) | Raises NORMAL to HIGH once on an open request. |
| ASSIGN_DEPARTMENT | AssignmentService.assignDepartment(scope, requestId, department) | Fills an unassigned request using staff on duty in the original department. Pass the stored department code. A different department on an eligible request raises RULE_ACTION_NOT_ALLOWED. |
| ESCALATE | SlaService.escalate(scope, requestId, 1) | Applies the first overdue level once. Level 2 belongs to the SLA timer. A rule reacting to an existing breach must not notify again. |

True means the service applied the action. False means no change was eligible. For example, an unavailable team leaves a request in the existing retry queue. The methods cannot change payment state or order status. Phase 5 owns NOTIFY_ROLE and the automation_run record. Deduplicate by rule and event, including when handling a delivery retry. Do not cascade rule output back into the same execution.

## Report inputs

Read eventId, eventType, tenantId, venueId and occurredAt from each payload. Deduplicate the projection by eventId. The relay also sets X-Event-Id and X-Event-Type. Use the venue time zone for daily reporting.

| Event | Use |
| --- | --- |
| request.created | Count one new request. Includes requestId, requestTypeId, priority, status, department and dueAt. |
| request.status_changed | Use status DONE and resolveSeconds for completion time. A reopened request can reach DONE again. Reconcile by requestId when reporting final resolution. |
| request.sla_breached | Count one breach. The payload includes priority, requestTypeId, department, dueAt and level. |
| request.escalated | Level 2 follow-up. Do not count a second breach. |
| ticket.late | Use ticketId, orderId and department for the late-ticket trigger. |

## Checks in the shared environment

1. Replay a request.created event. Verify one automation run per matching rule and one request in the report.
2. Deliver a breach to ESCALATE while the scheduler runs. Verify a single supervisor notification and no early manager escalation.
3. Compare the report against completed, reopened and cancelled requests. Run the nightly reconciliation after a delayed event.
