package com.felipevelasque.wallet.statement.dto;

import java.util.List;

/** Our own page shape instead of Spring's {@code Page}, so the API contract does not follow framework changes. */
public record StatementResponse(List<StatementEntryResponse> entries, String nextCursor) {
}
