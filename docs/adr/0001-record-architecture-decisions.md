# 1. Record architecture decisions

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

Technical decisions get lost over time. Months later, nobody remembers why a lock is
pessimistic or why the balance lives in two places, and a well-meant "cleanup" can break
a guarantee the system depends on.

## Decision

Every significant decision is recorded as a short Markdown file in `docs/adr/`, numbered
in order, with: context, decision, alternatives considered and consequences.
ADRs are never edited after being accepted; a new ADR supersedes an old one.

## Alternatives considered

- **Only a "Technical decisions" section in the README:** fine for a summary, but it grows
  into a wall of text and loses the alternatives and trade-offs. The README links here instead.
- **Code comments:** good for *how*, poor for *why not something else*.

## Consequences

- Anyone (including future me) can understand the reasoning without reading every commit.
- Small cost: one short document per decision.
