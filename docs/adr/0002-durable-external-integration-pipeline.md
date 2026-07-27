# 0002 - Durable external integration pipeline

**Status:** proposed
**Date:** 2026-07-24
**Spec:** `docs/外部集成中心与简道云钉钉全链路实施计划.md`
**Deciders:** project owner (confirmation pending)

## Context

The resume screener must integrate with Jiandaoyun and DingTalk without making
remote systems the source of truth for local processing state. Pull jobs,
webhooks, retries, mappings, and outbound notifications must survive container
restarts and remain auditable. Jiandaoyun resume records can be discovered by a
scheduled pull or a manual full scan, and a user must be able to recover a
previously deleted local resume from the same remote record.

The current deployment runs one application replica. Real external credentials
are environment-specific and saving connector configuration alone is not proof
that a remote connection works.

## Decision

1. Integration tasks, schedules, cursors, external-record mappings, webhook
   inbox entries, and outbound events are persisted in PostgreSQL and are the
   source of truth for orchestration state.
2. Jiandaoyun v5 list queries use `data_id` plus `limit` cursor pagination.
3. Scheduled pulls use a persisted cursor for incremental processing. Manual
   pulls start from the beginning so they can reconcile older records and
   restore a local resume that was deleted after a previous import.
4. Pull and webhook ingestion converge on the same mapping and idempotency
   rules. A mapping suppresses duplicate processing only when the source resume
   attachment is unchanged and the mapped local resume is still active.
5. The source content hash is calculated from the configured resume attachment
   field, not from the whole Jiandaoyun record. AI scores and other local
   results written back to the form therefore do not trigger a new import.
6. Automatic failures have a finite attempt limit. A task moves to
   `RETRY_WAIT` while attempts remain and to `DEAD_LETTER` when the limit is
   reached; manual retry creates an auditable follow-up task.
7. Task and schedule claiming use database row locks. This ADR authorizes one
   application replica only; multi-replica deployment requires a non-blocking
   claim strategy such as PostgreSQL `SKIP LOCKED` and an explicit lease model.
8. Connector health is reported as verified only after a live remote probe.
   Merely storing configuration must not produce a successful connection state.
9. The current Jiandaoyun v5 pull implementation does not expose an overlap
   window or automatic parse/screen switches. `overlapSeconds` remains a
   reserved schedule field set to zero until a stable remote update-time filter
   is verified against a real Jiandaoyun application.
10. Connector capabilities exposed by the management API are executable task
    types, not roadmap claims. Jiandaoyun currently exposes `PULL_RESUME` only;
    DingTalk exposes no task until a corresponding durable worker exists.

## Consequences

- Jobs and progress survive restarts and can be inspected or retried.
- Normal scheduled operation avoids rescanning the complete Jiandaoyun form,
  while a manual full scan remains the recovery path for deleted local data.
- Changes to non-source fields, including AI write-back fields, do not create a
  periodic re-import loop.
- Failed records eventually stop consuming worker capacity and remain visible
  for manual recovery.
- Database state and migrations become operational dependencies for all
  integration workers.
- Horizontal scaling is intentionally deferred until task claiming is upgraded
  and load-tested.
- Operators cannot configure behavior that the worker does not execute;
  deleted local resumes are recovered through a manual full scan instead of a
  time-overlap claim.

## Alternatives considered

- **Keep tasks and cursors in memory:** simpler, but loses work and pagination
  progress on restart.
- **Hash the complete remote record:** easy to implement, but local AI
  write-back changes the record and causes repeated imports.
- **Always perform a full scan:** supports recovery but becomes increasingly
  expensive as the form grows.
- **Always use an incremental cursor:** efficient, but cannot rediscover an old
  mapped record after the local resume has been deleted.
- **Retry forever:** avoids declaring failure, but can permanently consume
  worker capacity and hides records that require human intervention.
