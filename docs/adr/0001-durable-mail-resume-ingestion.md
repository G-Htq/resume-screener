# 0001 - Durable, ordered mail resume ingestion

**Status:** proposed
**Date:** 2026-07-23
**Spec:** user request in the deployment/support task; no separate product spec exists
**Deciders:** project owner (confirmation pending)

## Context

The previous IMAP flow treated every attachment with an allowed office-document
extension as a resume, created a resume record immediately, and submitted LLM
parsing to a bounded in-memory executor. Non-resume documents could therefore be
analyzed, a large inbox could exhaust the executor or exceed the HTTP timeout,
and queued work could be lost when the container restarted.

The deployment currently runs one application container and reuses the existing
1Panel PostgreSQL and Redis services. Mail volume may be large and may contain
spam or unrelated attachments.

## Decision

1. Manual IMAP collection runs outside the HTTP request and returns `202`
   immediately.
2. Messages and parse jobs are ordered by the original mail date, then database
   id, so older submissions are handled first.
3. Attachments first undergo local text extraction and deterministic resume
   classification. Rejected files are logged and removed without creating a
   resume or invoking an LLM.
4. Accepted attachments create a `QUEUED` resume and a durable queue record in
   `email_import_log`.
5. A single scheduled consumer processes at most one queue item at a time. Queue
   state and retry count survive container restarts; failed parsing is retried up
   to three times.
6. Automatic screening after parsing is optional and defaults to disabled,
   because it multiplies LLM calls by the number of enabled jobs.
7. This implementation assumes one application replica. Horizontal replicas
   require a database claim operation using row locking (`SKIP LOCKED`) before
   enabling more than one consumer.

## Consequences

- HTTP timeouts no longer cancel or hide a long inbox collection.
- Non-resume attachments do not consume LLM tokens and remain auditable in the
  import history.
- Parsing throughput is deliberately limited to one resume at a time, favoring
  stability and predictable provider rate usage over maximum throughput.
- Existing incorrectly imported resume records are preserved for manual review;
  the classifier only applies to new mail attachments.
- Local document extraction still consumes CPU and memory, so attachment size
  limits remain mandatory.

## Alternatives considered

- **Parse immediately while collecting:** simple, but blocks mail collection and
  can exceed the frontend timeout.
- **Use the existing in-memory executor:** faster parallelism, but loses queued
  tasks on restart and is vulnerable to provider rate limits.
- **Deploy a new Redis-backed queue:** durable and scalable, but duplicates or
  couples to the user's existing 1Panel Redis deployment and adds operational
  configuration. The database queue is sufficient for the current single-app
  deployment.
- **Use an LLM to classify every attachment:** more flexible, but spends tokens
  on spam and unrelated files and adds another failure point before queuing.
