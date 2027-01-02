package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.CheckRule;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.EvidenceSource;
import com.kronos.benchmark.worker.result.Metrics;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Whether we delivered the load, and how the application handled the requests. Neither changes the verdict on its own
 * (decision 105): a shortfall that k6 accounts for with dropped iterations is reported with its size, against the
 * proposed loss tolerance as a reference only. The run is INVALID, shown as "Needs review", only when the evidence of
 * the delivery is unreliable: a shortfall that the dropped iterations do not explain, or no summary of k6 at all. How
 * the requests were handled is reported against proposed limits and never fails the application, until those limits are
 * approved. It is INCOMPLETE only when not one request of an operation was served correctly, because then nothing shows
 * that the application works at all.
 */
final class PerformanceVerifier {

    private static final int BLOCK_SECONDS = 10;
    /** The pace rule compares the third minute with the second one. */
    private static final int PACE_SECONDS = 180;

    private static final CheckRule DELIVERED = rule("load-delivered", "Kronos sent the agreed load",
            "Every planned operation of the measured load sent. A shortfall that k6 accounts for is reported, not "
                    + "judged; the proposed loss tolerance is only a reference. A shortfall without evidence needs a "
                    + "review",
            EvidenceSource.OBSERVED);
    private static final CheckRule SERVED = rule("served", "The application answered every request",
            "A success or a business refusal for every request. Errors are compared with the proposed tolerance in "
                    + "every block of 10 seconds, by send time: reported, not judged", EvidenceSource.BOTH);
    private static final CheckRule RACE_SERVED = rule("served", "Every user of the race got an answer",
            "A success or a business refusal for every user. Errors are reported, not judged", EvidenceSource.BOTH);
    private static final CheckRule PACE = rule("keeps-pace", "Open work does not keep growing",
            "Minute 3 has hardly more open operations than minute 2. A proposed rule: reported, not judged",
            EvidenceSource.BOTH);
    private static final String NOT_APPROVED = "The limit is a proposal and not approved, so this is reported and does "
            + "not change the verdict";

    private final Evidence evidence;
    private final Metrics metrics;
    private final Workload workload;

    private PerformanceVerifier(Evidence evidence, Metrics metrics) {
        this.evidence = evidence;
        this.metrics = metrics;
        this.workload = evidence.workload();
    }

    static List<Check> verify(Evidence evidence, Metrics metrics) {
        if (evidence.load().measuredStartMillis() == null) {
            String actual = "The measured part never started";
            return List.of(DELIVERED.result(CheckStatus.INVALID, actual), SERVED.result(CheckStatus.INCOMPLETE, actual),
                    PACE.result(CheckStatus.NOT_APPLICABLE, actual));
        }
        PerformanceVerifier verifier = new PerformanceVerifier(evidence, metrics);
        return evidence.workload().isRace() ? verifier.race() : verifier.sustained();
    }

    private static CheckRule rule(String id, String description, String expected, EvidenceSource source) {
        return new CheckRule("performance." + id, CheckGroup.PERFORMANCE, description, expected, source);
    }

    private List<Check> race() {
        boolean all = metrics.submitted() == workload.users();
        return List.of(
                DELIVERED.result(all ? CheckStatus.PASS : CheckStatus.INVALID,
                        metrics.submitted() + " of " + workload.users() + " users sent their request, within "
                                + metrics.launchSpreadMillis() + " ms"),
                raceAnswers(),
                PACE.result(CheckStatus.NOT_APPLICABLE, "A race has no constant load"));
    }

    /** How many users got a space or a business refusal, against the expected numbers of the race. */
    private Check raceAnswers() {
        List<Attempt> requests = evidence.of(ParkingBenchmark.RESERVE).filter(item -> item.record() != null).toList();
        int winners = ReservationVerifier.winners(workload);
        long served = requests.stream().filter(Attempt::servedCorrectly).count();
        String actual = served + " of " + workload.users() + " users got a space or a business refusal ("
                + outcomes(requests) + "). Expected: " + winners + " successes and " + (workload.users() - winners)
                + " business refusals";
        if (requests.isEmpty() || served == 0) {
            return RACE_SERVED.result(CheckStatus.INCOMPLETE, actual + ". Not one request was served correctly, so "
                    + "nothing shows that the application handles reservations", List.of(),
                    "Look at the outcomes and the errors of the requests");
        }
        if (served == workload.users()) {
            return RACE_SERVED.result(CheckStatus.PASS, actual);
        }
        List<String> others = requests.stream().filter(item -> !item.servedCorrectly()).map(Attempt::describe).toList();
        return RACE_SERVED.result(CheckStatus.REPORTED, actual + ". No approved limit exists for errors, so they are "
                + "reported and do not change the verdict", others, "Look at the outcomes. Errors, timeouts and "
                + "unexpected refusals count as not served");
    }

    /** Counts of every outcome, for example "80 SUCCESS, 906 REJECTED, 14 TECHNICAL_ERROR". */
    private static String outcomes(List<Attempt> requests) {
        Map<Outcome, Long> counts = requests.stream()
                .collect(Collectors.groupingBy(Attempt::outcome, TreeMap::new, Collectors.counting()));
        return counts.entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey())
                .collect(Collectors.joining(", "));
    }

    private List<Check> sustained() {
        Check delivered = delivered();
        return List.of(delivered, onlyWithFullLoad(served(), delivered), onlyWithFullLoad(pace(), delivered));
    }

    /**
     * The planned load against what was sent, with the blocks of 10 seconds that fell short, so that a local gap is
     * never hidden behind the total. A shortfall is reported, and does not change the verdict, when the iterations
     * that k6 dropped account for it. Otherwise records are missing or damaged, and the run needs a review
     * (decision 105). k6 counts its drops over the whole test, so the comparison is only an upper bound; lost records
     * are judged on their own by {@code reconciliation.records}. The texts say what was observed and name no cause: k6
     * drops an iteration when no virtual user is free, whatever keeps them busy (decision 121).
     */
    private Check delivered() {
        List<String> offenders = new ArrayList<>();
        long scheduled = 0;
        long submitted = 0;
        for (Block block : blocks()) {
            scheduled += block.scheduled();
            submitted += block.submitted();
            // One operation may fall on the other side of a block's border.
            if (block.scheduled() - block.submitted() > 1) {
                offenders.add(block.name() + ": " + block.submitted() + " of " + block.scheduled() + " sent");
            }
        }
        String actual = metrics.submitted() + " of " + metrics.scheduled() + " sent, k6 dropped "
                + metrics.dropped() + " in the whole test, " + virtualUsers() + " of " + workload.maxVUs()
                + " virtual users in the pool";
        long missing = scheduled - submitted;
        if (missing <= 0) {
            return DELIVERED.result(CheckStatus.PASS, actual);
        }
        String shortfall = actual + ". Workload delivery: " + percent(submitted, scheduled)
                + "% delivered, " + missing + " planned operations not sent (" + percent(missing, scheduled) + "%, "
                + (missing > evidence.limits().allowedLoss(scheduled) ? "above" : "within")
                + " the proposed reference of " + evidence.limits().lossTolerancePercent().toPlainString()
                + "%, which is not approved)";
        String hint = "Compare the virtual users, the load generator and the response times, then repeat the run";
        if (evidence.load().summary() == null) {
            return DELIVERED.result(CheckStatus.INVALID, shortfall + ". k6 left no summary, so Kronos cannot tell whether "
                    + "they were dropped or their records are lost. The run needs a review before its numbers are "
                    + "used; it does not count as a failure of the application", offenders, hint);
        }
        if (missing > metrics.dropped()) {
            return DELIVERED.result(CheckStatus.INVALID, shortfall + ". k6 dropped only " + metrics.dropped()
                    + ", so " + (missing - metrics.dropped()) + " have no record and no known cause. The run needs a "
                    + "review before its numbers are used; it does not count as a failure of the application",
                    offenders, hint);
        }
        return DELIVERED.result(CheckStatus.REPORTED, shortfall + ". k6 dropped these iterations, because no virtual "
                + "user was free. Too few virtual users, a limit of Kronos or slow responses can be the cause: these "
                + "numbers do not show which. Reported, not judged: it does not change the verdict", offenders, hint);
    }

    /**
     * A share in percent, rounded to three decimals. Where that would turn it into a whole percent that it is not, it
     * keeps more: 269,999 of 270,000 is 99.9996% and not 100%, and 13,499 of 270,000 is 4.9996% and not 5%.
     */
    private static String percent(long part, long whole) {
        boolean wholePercent = part * 100 % whole == 0;
        BigDecimal share;
        int decimals = 3;
        do {
            share = BigDecimal.valueOf(part * 100)
                    .divide(BigDecimal.valueOf(whole), decimals++, RoundingMode.HALF_UP).stripTrailingZeros();
        } while (share.scale() <= 0 && !wholePercent);
        return share.toPlainString();
    }

    private String virtualUsers() {
        return evidence.load().summary() == null ? "?" : String.valueOf(evidence.load().summary().peakVUs());
    }

    private Check served() {
        List<String> offenders = new ArrayList<>();
        List<String> unproven = new ArrayList<>();
        long served = 0;
        for (Block block : blocks()) {
            served += block.served();
            long lost = block.submitted() - block.served();
            long allowed = evidence.limits().allowedLoss(block.submitted());
            // Accepted work without a known end may have been served. Only the rest is proven.
            if (lost - block.open() > allowed) {
                offenders.add(block.name() + ": " + lost + " of " + block.submitted() + " not served");
            } else if (lost > allowed) {
                unproven.add(block.name() + ": " + block.open() + " of " + block.submitted()
                        + " accepted without a final outcome");
            }
        }
        String actual = served + " of " + metrics.submitted() + " served correctly";
        List<String> unused = unusedOperations();
        if (!unused.isEmpty()) {
            return SERVED.result(CheckStatus.INCOMPLETE, actual + ". Not one request of " + String.join(" and ", unused)
                    + " was served correctly, so nothing shows that the application handles them", unused,
                    "Look at the outcomes and the errors of these operations");
        }
        if (offenders.isEmpty() && unproven.isEmpty()) {
            return SERVED.result(CheckStatus.PASS, actual);
        }
        List<String> blocks = new ArrayList<>(offenders);
        blocks.addAll(unproven);
        return SERVED.result(CheckStatus.REPORTED, actual + ". " + blocks.size() + " blocks of " + BLOCK_SECONDS
                + " seconds lost more than the proposed " + evidence.limits().lossTolerancePercent().toPlainString()
                + "%. " + NOT_APPROVED, blocks,
                "Look at the outcomes. Errors, timeouts and unexpected refusals count as not served");
    }

    /** Operations that were sent in the measured part, but not once served correctly. */
    private List<String> unusedOperations() {
        Map<String, long[]> byType = new TreeMap<>();
        for (Attempt attempt : evidence.measured()) {
            if (attempt.record() != null) {
                long[] counts = byType.computeIfAbsent(attempt.operation().type().plural(), type -> new long[2]);
                counts[0]++;
                counts[1] += attempt.servedCorrectly() ? 1 : 0;
            }
        }
        return byType.entrySet().stream().filter(entry -> entry.getValue()[1] == 0)
                .map(entry -> entry.getValue()[0] + " " + entry.getKey()).toList();
    }

    private Check pace() {
        if (!judgesPace(workload)) {
            return PACE.result(CheckStatus.NOT_APPLICABLE, "Needs a test of at least " + PACE_SECONDS + " seconds");
        }
        double growth = growth(metrics.series());
        double allowed = evidence.limits().lossTolerancePercent()
                .multiply(BigDecimal.valueOf(workload.ratePerSecond())).doubleValue() / 100;
        if (growth < 0) {
            return PACE.result(CheckStatus.PASS, String.format(Locale.ROOT,
                    "Open operations shrink by %.1f per second, a growth of at most %.1f is allowed", -growth, allowed));
        }
        String actual = String.format(Locale.ROOT, "Open operations grow by %.1f per second, at most %.1f are allowed",
                growth, allowed);
        if (growth <= allowed) {
            return PACE.result(CheckStatus.PASS, actual);
        }
        double certain = growth - unknownGrowth();
        if (certain <= allowed) {
            String range = certain < 0 ? "change by between %.1f fewer and %.1f more" : "grow by %.1f to %.1f";
            return PACE.result(CheckStatus.REPORTED, String.format(Locale.ROOT, "Open operations " + range + " per second, "
                            + "at most %.1f are proposed. It is not known when some operations were finished. "
                            + "%s", Math.abs(certain), growth, allowed, NOT_APPROVED), List.of(),
                    "Complete the evidence first, see the group \"reconciliation\"");
        }
        return PACE.result(CheckStatus.REPORTED, actual.replace("are allowed", "are proposed") + ". " + NOT_APPROVED,
                List.of(), "The application accepts work faster than it finishes it");
    }

    /**
     * The part of the growth that comes from operations with an unknown end. They count as open until the end of the
     * load, which is the worst case. In the best case each of them was finished when minute 3 began, or at once.
     */
    private double unknownGrowth() {
        long start = evidence.load().measuredStartMillis();
        long seconds = evidence.measured().stream()
                .filter(attempt -> attempt.accepted() && attempt.finalMillis() == null)
                .mapToLong(attempt -> (attempt.record().sentMillis() - start) / 1_000)
                .map(second -> PACE_SECONDS - Math.max(second, 120))
                .filter(inMinute3 -> inMinute3 > 0)
                .sum();
        return seconds / 60.0 / 60.0;
    }

    /** A race and a short load have no growth of open work that could be judged. */
    static boolean judgesPace(Workload workload) {
        return !workload.isRace() && workload.durationSeconds() >= PACE_SECONDS;
    }

    /** How many open operations minute 3 has more than minute 2, per second. */
    static double growth(List<Metrics.Second> series) {
        return (averageOutstanding(series, 120, 180) - averageOutstanding(series, 60, 120)) / 60;
    }

    private static double averageOutstanding(List<Metrics.Second> series, int from, int to) {
        return series.stream()
                .filter(second -> second.second() >= from && second.second() < to)
                .mapToLong(Metrics.Second::outstanding)
                .average()
                .orElse(0);
    }

    /** Without reliable evidence of the load, a bad result proves nothing about the application. */
    private static Check onlyWithFullLoad(Check check, Check delivered) {
        if (check.status() != CheckStatus.FAIL || delivered.status() != CheckStatus.INVALID) {
            return check;
        }
        return check.withStatus(CheckStatus.INVALID)
                .withActual(check.actual() + ". Not judged, because the evidence of the load needs a review");
    }

    private record Block(int from, int to, long scheduled, long submitted, long served, long open) {

        private String name() {
            return "seconds " + from + " to " + to;
        }
    }

    private List<Block> blocks() {
        int duration = workload.durationSeconds();
        int count = (duration + BLOCK_SECONDS - 1) / BLOCK_SECONDS;
        long[] submitted = new long[count];
        long[] served = new long[count];
        long[] open = new long[count];
        long start = evidence.load().measuredStartMillis();
        for (Attempt attempt : evidence.measured()) {
            if (attempt.record() != null) {
                long block = (attempt.record().sentMillis() - start) / (BLOCK_SECONDS * 1_000L);
                int index = (int) Math.min(block, count - 1);
                submitted[index]++;
                served[index] += attempt.servedCorrectly() ? 1 : 0;
                open[index] += attempt.outcome() == Outcome.PENDING ? 1 : 0;
            }
        }
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int from = i * BLOCK_SECONDS;
            int to = Math.min(duration, from + BLOCK_SECONDS);
            blocks.add(new Block(from, to, (long) (to - from) * workload.ratePerSecond(), submitted[i], served[i],
                    open[i]));
        }
        return blocks;
    }
}
