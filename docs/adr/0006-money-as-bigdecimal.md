# 6. Money as `BigDecimal` / `NUMERIC(19,2)`

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

`double` and `float` are binary floating point: `0.1 + 0.2` is `0.30000000000000004`.
Rounding errors in money are unacceptable.

## Decision

- Java: `BigDecimal`, with at most 2 decimal places validated on input.
- Database: `NUMERIC(19, 2)`, exact decimal arithmetic.
- Comparisons use `compareTo`, never `equals` (`new BigDecimal("1.0").equals(new BigDecimal("1.00"))`
  is `false` because the scale differs).
- Amounts travel in JSON as numbers with up to 2 decimals.

## Alternatives considered

- **`long` in cents:** exact and fast, and a valid choice. Rejected because `BigDecimal`
  maps directly to `NUMERIC`, is the idiomatic Java type for money, and avoids converting
  units (cents to reais) at every boundary.
- **`double`:** rejected outright.

## Consequences

- No rounding errors.
- `BigDecimal` is more verbose, and `equals` must be avoided.
