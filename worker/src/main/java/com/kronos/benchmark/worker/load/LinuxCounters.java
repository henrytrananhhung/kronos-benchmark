package com.kronos.benchmark.worker.load;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Counters of Linux at one moment. CPU and memory of the machine are visible in a container unchanged; the network
 * counters are those of the container alone. Null where this system has no such information.
 */
record LinuxCounters(
        long k6Ticks, Double k6Megabytes, Double k6PeakMegabytes, Cpu machine, Double machineMemoryPercent,
        Traffic traffic, Tcp tcp) {

    /** Ticks since the start of the machine. */
    record Cpu(long busy, long total) {
    }

    record Traffic(long received, long sent) {
    }

    record Tcp(long sentSegments, long retransmitted, long failedConnections, long connections) {
    }

    /** Positions after the process name in /proc/PID/stat. */
    private static final int USER_TIME = 11;
    private static final int SYSTEM_TIME = 12;
    /** Processor time of the processes that this one started and that have ended. */
    private static final int ENDED_USER_TIME = 13;
    private static final int ENDED_SYSTEM_TIME = 14;
    /** Positions in the first line of /proc/stat, after its name. The two guest fields after them are already in user time. */
    private static final int IDLE = 3;
    private static final int WAITING_FOR_DISK = 4;
    private static final int CPU_FIELDS = 8;

    /** @throws IOException when the process has ended, or this is not Linux */
    static LinuxCounters read(Path proc, long processId) throws IOException {
        Path process = proc.resolve(String.valueOf(processId));
        String[] fields = fields(process);
        List<String> status = Files.readAllLines(process.resolve("status"));
        return read(proc, Long.parseLong(fields[USER_TIME]) + Long.parseLong(fields[SYSTEM_TIME]),
                megabytes(status, "VmRSS:"), megabytes(status, "VmHWM:"));
    }

    /** After the end of k6, whose memory cannot be read any more. */
    static LinuxCounters afterEnd(Path proc, long k6Ticks) {
        return read(proc, k6Ticks, null, null);
    }

    /**
     * Processor time of all processes that this program started and that have ended. Its growth is the whole processor
     * time of k6, as soon as k6 has ended.
     */
    static long endedTicks(Path proc) throws IOException {
        String[] fields = fields(proc.resolve("self"));
        return Long.parseLong(fields[ENDED_USER_TIME]) + Long.parseLong(fields[ENDED_SYSTEM_TIME]);
    }

    private static LinuxCounters read(Path proc, long k6Ticks, Double k6Megabytes, Double k6PeakMegabytes) {
        return new LinuxCounters(k6Ticks, k6Megabytes, k6PeakMegabytes,
                cpu(lines(proc.resolve("stat"))), memoryPercent(lines(proc.resolve("meminfo"))),
                traffic(lines(proc.resolve("net/dev"))), tcp(lines(proc.resolve("net/snmp"))));
    }

    private static String[] fields(Path process) throws IOException {
        String stat = Files.readString(process.resolve("stat"));
        // The process name is in brackets and may contain spaces.
        return stat.substring(stat.lastIndexOf(')') + 2).split(" ");
    }

    private static List<String> lines(Path file) {
        try {
            return Files.readAllLines(file);
        } catch (IOException e) {
            return List.of();
        }
    }

    private static Cpu cpu(List<String> lines) {
        if (lines.isEmpty() || !lines.getFirst().startsWith("cpu ")) {
            return null;
        }
        String[] fields = lines.getFirst().substring(4).trim().split(" +");
        long total = 0;
        for (int i = 0; i < Math.min(CPU_FIELDS, fields.length); i++) {
            total += Long.parseLong(fields[i]);
        }
        return new Cpu(total - Long.parseLong(fields[IDLE]) - Long.parseLong(fields[WAITING_FOR_DISK]), total);
    }

    private static Double memoryPercent(List<String> lines) {
        Double total = megabytes(lines, "MemTotal:");
        Double available = megabytes(lines, "MemAvailable:");
        return total == null || available == null ? null : (total - available) / total * 100;
    }

    /** A line such as "VmRSS:   123456 kB". */
    private static Double megabytes(List<String> lines, String name) {
        return lines.stream().filter(line -> line.startsWith(name))
                .map(line -> Double.parseDouble(line.replaceAll("\\D", "")) / 1024).findFirst().orElse(null);
    }

    /** All network cards except the computer's connection to itself. */
    private static Traffic traffic(List<String> lines) {
        long received = 0;
        long sent = 0;
        boolean found = false;
        for (String line : lines) {
            int colon = line.indexOf(':');
            if (colon < 0 || line.substring(0, colon).trim().equals("lo")) {
                continue;
            }
            String[] fields = line.substring(colon + 1).trim().split(" +");
            received += Long.parseLong(fields[0]);
            sent += Long.parseLong(fields[8]);
            found = true;
        }
        return found ? new Traffic(received, sent) : null;
    }

    /** Two lines: the names of the counters, then their values. */
    private static Tcp tcp(List<String> lines) {
        List<String[]> rows = lines.stream().filter(line -> line.startsWith("Tcp:")).map(line -> line.split(" ")).toList();
        if (rows.size() != 2) {
            return null;
        }
        List<String> names = List.of(rows.getFirst());
        String[] values = rows.getLast();
        int[] positions = {names.indexOf("OutSegs"), names.indexOf("RetransSegs"), names.indexOf("AttemptFails"),
            names.indexOf("CurrEstab")};
        for (int position : positions) {
            if (position < 0 || position >= values.length) {
                return null;
            }
        }
        return new Tcp(Long.parseLong(values[positions[0]]), Long.parseLong(values[positions[1]]),
                Long.parseLong(values[positions[2]]), Long.parseLong(values[positions[3]]));
    }
}
