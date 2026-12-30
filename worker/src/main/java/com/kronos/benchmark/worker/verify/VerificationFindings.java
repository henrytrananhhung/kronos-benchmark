package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.MatchingSummary;
import com.kronos.benchmark.worker.result.Metrics;
import java.util.List;

/** What the verification found out. */
public record VerificationFindings(Metrics metrics, MatchingSummary matching, List<Check> checks, List<String> notes) {
}
