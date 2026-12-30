package com.kronos.benchmark.worker.load;

import java.util.List;

/** The content of the record file that k6 wrote. */
record RecordContent(Long measuredStartMillis, List<OperationRecord> records, int unreadableLines) {
}
