package com.kronos.benchmark.worker.monitoring;

import static com.kronos.benchmark.worker.monitoring.FakeGoogle.buckets;
import static com.kronos.benchmark.worker.monitoring.FakeGoogle.decimal;
import static com.kronos.benchmark.worker.monitoring.FakeGoogle.whole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import com.kronos.benchmark.core.model.monitoring.DatabaseLink;
import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.Metric.Point;
import com.kronos.benchmark.core.model.monitoring.MetricKind;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Setting;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.run.LoadTiming;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CollectorsTest {

    private static final MonitoredResource SERVICE =
            new MonitoredResource(ResourceType.CLOUD_RUN, "parking-api", "asia-southeast1");
    private static final MonitoredResource DATABASE = new MonitoredResource(ResourceType.CLOUD_SQL, "parking-db", null);
    /** Measured from 10:00:30 to 10:03:30, so the minutes that end at 10:02 and 10:03 are full. */
    private static final LoadWindow SUSTAINED = window("sustained-1", "10:00:27", "10:00:30", "10:03:30", "10:03:32");
    private static final Minutes MINUTES = Minutes.of(SUSTAINED, List.of(SUSTAINED));
    private static final Instant TEN = at("10:00:00");

    private final FakeGoogle google = new FakeGoogle();
    private final GoogleClient client = new GoogleClient(google.addresses(), Duration.ofMillis(1));
    private final CloudRunCollector cloudRun = new CloudRunCollector(client);
    private final CloudSqlCollector cloudSql = new CloudSqlCollector(client);

    @AfterEach
    void stop() {
        google.close();
    }

    static Instant at(String time) {
        return Instant.parse("2026-12-20T" + time + "Z");
    }

    static LoadWindow window(String id, String started, String from, String to, String ended) {
        return new LoadWindow(id, new LoadTiming(at(started), at(from), at(to), at(ended)));
    }

    private Metric cloudRun(String id) {
        return metric(cloudRun.metrics(FakeGoogle.PROJECT, SERVICE, MINUTES, MissingReason.NOT_YET_VISIBLE), id);
    }

    private Metric cloudSql(String id) {
        return metric(cloudSql.metrics(FakeGoogle.PROJECT, DATABASE, MINUTES, MissingReason.NOT_YET_VISIBLE), id);
    }

    private static Metric metric(List<Metric> metrics, String id) {
        return metrics.stream().filter(metric -> metric.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("the average takes only full minutes of the load, the highest minute every minute that touches it")
    void fullMinutes() {
        google.series.put("cpu/utilization", List.of(decimal("", at("10:00:00"), 0.99, 0.80, 0.40, 0.50, 0.10, 0.97)));

        Metric cpu = cloudSql("cpu");

        assertThat(cpu.overall()).isEqualTo(45.0);
        // Before and after the load there was more, but that was not the load.
        assertThat(cpu.highestMinute()).isEqualTo(80.0);
        assertThat(cpu.points()).extracting(Point::value)
                .containsExactly(null, 99.0, 80.0, 40.0, 50.0, 10.0, 97.0, null);
        // The minute until 10:01 has its middle at 10:00:30, which is the start of the measured load.
        assertThat(cpu.points().get(2).second()).isZero();
    }

    @Test
    @DisplayName("a short load has no full minute, so it has no average, and the reason is not hidden")
    void shortLoad() {
        google.series.put("cpu/utilization", List.of(decimal("", at("10:01:00"), 0.30, 0.20)));
        LoadWindow race = window("race", "10:00:10", "10:00:40", "10:00:43", "10:00:45");

        Metric cpu = metric(cloudSql.metrics(FakeGoogle.PROJECT, DATABASE, Minutes.of(race, List.of(race)),
                MissingReason.NOT_YET_VISIBLE), "cpu");

        assertThat(cpu.overall()).isNull();
        assertThat(cpu.highestMinute()).isEqualTo(30.0);
        assertThat(cpu.missing()).isNull();
    }

    @Test
    @DisplayName("a minute of another execution is not shown in the charts of this one")
    void severalExecutions() {
        LoadWindow next = window("sustained-2", "10:05:10", "10:05:13", "10:08:13", "10:08:15");

        List<Instant> first = Minutes.of(SUSTAINED, List.of(SUSTAINED, next)).shown();
        List<Instant> second = Minutes.of(next, List.of(SUSTAINED, next)).shown();

        assertThat(first).first().isEqualTo(at("09:59:00"));
        assertThat(first).last().isEqualTo(at("10:05:00"));
        assertThat(second).first().isEqualTo(at("10:05:00"));
        assertThat(second).last().isEqualTo(at("10:11:00"));
    }

    @Test
    @DisplayName("requests of all revisions are added; a class without requests is zero, but a minute without data is a gap")
    void requests() {
        google.series.put("request_count", List.of(
                whole("\"response_code_class\":\"2xx\"", at("10:01:00"), 600, 5_400, 4_800),
                whole("\"response_code_class\":\"2xx\"", at("10:02:00"), 600),
                whole("\"response_code_class\":\"5xx\"", at("10:03:00"), 1_200)));

        assertThat(cloudRun("requests").overall()).isEqualTo(100.0);
        assertThat(cloudRun("answers5xx").points()).extracting(Point::value)
                .containsExactly(null, null, 0.0, 0.0, 20.0, null, null, null);
        // 1,200 of the 12,000 requests in the two full minutes, not the average of 0 % and 20 %.
        assertThat(cloudRun("errorShare").overall()).isEqualTo(10.0);
        assertThat(cloudRun("answers4xx").highestMinute()).isZero();
    }

    @Test
    @DisplayName("percentiles come from the merged buckets, and are never an average of percentiles")
    void percentiles() {
        google.series.put("request_latencies", List.of(
                buckets(at("10:02:00"), 5, 900, 0, 0, 0),
                buckets(at("10:03:00"), 30, 0, 0, 100, 0)));

        Metric p50 = cloudRun("latencyP50");
        Metric p95 = cloudRun("latencyP95");

        // 1,000 answers: number 500 is in the first bucket, number 950 in the middle of the third.
        assertThat(p50.overall()).isCloseTo(5.556, within(0.001));
        assertThat(p95.overall()).isEqualTo(30.0);
        assertThat(p95.highestMinute()).isEqualTo(39.0);
        assertThat(p95.kind()).isEqualTo(MetricKind.ESTIMATED);
        // Weighted by the number of requests.
        assertThat(cloudRun("latencyMean").overall()).isEqualTo(7.5);
    }

    @Test
    @DisplayName("above the last bucket nothing is known, and different buckets give no percentile at all")
    void limitsOfBuckets() {
        Distribution high = new Distribution(10, 90, new double[] {10, 20}, new long[] {0, 0, 10});
        Distribution other = new Distribution(10, 10, new double[] {50}, new long[] {10, 0});

        assertThat(high.percentile(0.99)).isEqualTo(20);
        assertThat(high.plus(other).percentile(0.99)).isNull();
        assertThat(high.plus(other).average()).isEqualTo(50);
    }

    @Test
    @DisplayName("instances of all states and revisions are added per minute before the highest is taken")
    void instances() {
        google.series.put("container/instance_count", List.of(
                whole("\"state\":\"active\"", at("10:01:00"), 2, 8, 6),
                whole("\"state\":\"idle\"", at("10:01:00"), 9, 1, 2),
                whole("\"state\":\"active\"", at("10:03:00"), 3)));

        // Separate maxima would give 8 + 9 + 3.
        assertThat(cloudRun("instances").highestMinute()).isEqualTo(11.0);
        assertThat(cloudRun("activeInstances").highestMinute()).isEqualTo(9.0);
    }

    @Test
    @DisplayName("engines other than PostgreSQL report their connections under another name")
    void connections() {
        google.series.put("network/connections", List.of(decimal("", at("10:02:00"), 40, 60)));
        assertThat(cloudSql("connections").overall()).isEqualTo(50.0);

        google.series.put("postgresql/num_backends", List.of(
                whole("\"database\":\"a\"", at("10:02:00"), 10, 10), whole("\"database\":\"b\"", at("10:02:00"), 5, 5)));
        assertThat(cloudSql("connections").overall()).isEqualTo(15.0);
    }

    @Test
    @DisplayName("what Google does not have is missing for a reason, and never zero")
    void missing() {
        google.answerFirst("memory/utilization", 403, "{\"error\":{\"message\":\"no access to parking-project-1\"}}", 1);
        google.answerFirst("disk/utilization", 403, "{\"error\":{\"details\":[{\"reason\":\"SERVICE_DISABLED\"}]}}", 1);
        google.answerFirst("read_ops_count", 503, "", 3);
        List<Metric> metrics =
                cloudSql.metrics(FakeGoogle.PROJECT, DATABASE, MINUTES, MissingReason.NOT_YET_VISIBLE);

        assertThat(metric(metrics, "cpu").missing()).isEqualTo(MissingReason.NOT_YET_VISIBLE);
        assertThat(metric(metrics, "memory").missing()).isEqualTo(MissingReason.NO_PERMISSION);
        assertThat(metric(metrics, "disk").missing()).isEqualTo(MissingReason.API_DISABLED);
        assertThat(metric(metrics, "diskReads").missing()).isEqualTo(MissingReason.ERROR);
        assertThat(metrics).allSatisfy(metric -> {
            assertThat(metric.overall()).isNull();
            assertThat(metric.highestMinute()).isNull();
            assertThat(metric.points()).isEmpty();
        });
    }

    @Test
    @DisplayName("a busy or failing Google is asked up to three times, a refusal only once")
    void retries() {
        google.series.put("cpu/utilization", List.of(decimal("", at("10:02:00"), 0.5, 0.5)));
        google.answerFirst("cpu/utilization", 429, "", 1);
        google.answerFirst("cpu/utilization", 500, "", 1);
        assertThat(cloudSql("cpu").overall()).isEqualTo(50.0);

        google.asked.clear();
        google.answerFirst("/instances/", 403, "{}", 1);
        assertThatThrownBy(() -> cloudSql.configuration(FakeGoogle.PROJECT, DATABASE, TEN))
                .isInstanceOf(GoogleException.class).hasMessageNotContaining(FakeGoogle.PROJECT);
        assertThat(google.asked).hasSize(1);
    }

    @Test
    @DisplayName("of a Cloud Run service only sizes and limits are kept, never its environment")
    void cloudRunConfiguration() {
        google.configurations.put("/services/parking-api", """
                {"name":"projects/p/locations/r/services/parking-api","uri":"https://parking-api-x.a.run.app",
                 "latestReadyRevision":"projects/p/locations/r/services/parking-api/revisions/parking-api-00042-abc",
                 "scaling":{"minInstanceCount":1},
                 "template":{"maxInstanceRequestConcurrency":80,"scaling":{"maxInstanceCount":20},
                  "containers":[{"name":"proxy","resources":{"limits":{"cpu":"100m","memory":"64Mi"}}},
                   {"name":"app","ports":[{"containerPort":8080}],
                    "env":[{"name":"DB_PASSWORD","value":"hunter2"}],
                    "resources":{"limits":{"cpu":"1500m","memory":"1Gi"},"cpuIdle":true}}]}}""");

        Snapshot snapshot = cloudRun.configuration(FakeGoogle.PROJECT, SERVICE, TEN);

        assertThat(snapshot.revision()).isEqualTo("parking-api-00042-abc");
        assertThat(snapshot.settings()).extracting(Setting::id, Setting::value).contains(
                tuple("cpu", "1.5"), tuple("memory", "1Gi"),
                tuple("concurrency", "80"),
                tuple("minInstances", "1"),
                tuple("maxInstances", "20"),
                tuple("cpuAllocation", "only-during-requests"),
                tuple("containers", "2"));
        assertThat(snapshot.settings().toString()).doesNotContain("hunter2", "PASSWORD", "parking-api", "run.app");
    }

    @Test
    @DisplayName("a connection limit that nobody has set is left out instead of guessed")
    void cloudSqlConfiguration() {
        google.configurations.put("/instances/parking-db", """
                {"databaseVersion":"POSTGRES_16","settings":{"tier":"db-custom-2-7680","dataDiskSizeGb":"50",
                 "availabilityType":"ZONAL","userLabels":{"team":"secret team"}}}""");
        assertThat(cloudSql.configuration(FakeGoogle.PROJECT, DATABASE, TEN).settings()).extracting(Setting::id)
                .containsExactly("engine", "tier", "availability", "diskSize");

        google.configurations.put("/instances/parking-db", """
                {"databaseVersion":"a text with spaces","settings":{"databaseFlags":[{"name":"max_connections","value":"200"}]}}""");
        assertThat(cloudSql.configuration(FakeGoogle.PROJECT, DATABASE, TEN).settings())
                .containsExactly(new Setting("maxConnections", "Maximum connections", "200", "connections"));
    }

    @Test
    @DisplayName("the computer of Kronos measures itself, and dropped packets are added up")
    void kronos() {
        google.series.put("nat/dropped_sent_packets_count", List.of(
                whole("\"nat_gateway_name\":\"a\"", at("10:00:00"), 100, 7, 0, 3, 5)));
        KronosVmCollector collector = new KronosVmCollector(client);

        List<Metric> metrics = collector.metrics(null, null, MINUTES, MissingReason.NO_DATA);

        assertThat(metric(metrics, "natDrops").overall()).isEqualTo(15.0);
        assertThat(google.asked).allSatisfy(address -> assertThat(address)
                .contains("/v3/projects/kronos-own-project/").contains("instance_id=\"123456789\""));
        assertThat(collector.configuration(null, null, TEN).settings())
                .containsExactly(new Setting("machineType", "Machine", "n2-standard-8", null));
    }

    @Test
    @DisplayName("Redis: sizes and limits from its configuration, its use per minute, and nothing of keys or values")
    void redis() {
        MonitoredResource cache = new MonitoredResource(ResourceType.REDIS, "parking-cache", "asia-southeast1");
        RedisCollector redis = new RedisCollector(client);
        google.configurations.put("/v1/projects/" + FakeGoogle.PROJECT + "/locations/asia-southeast1/instances/parking-cache", """
                {"tier":"STANDARD_HA","memorySizeGb":5,"redisVersion":"REDIS_7_2","replicaCount":1,
                 "authString":"secret-auth","redisConfigs":{"maxmemory-policy":"allkeys-lru"},"host":"10.0.0.3"}""");
        assertThat(redis.configuration(FakeGoogle.PROJECT, cache, TEN).settings()).extracting(Setting::id, Setting::value)
                .containsExactly(tuple("tier", "STANDARD_HA"), tuple("memorySize", "5"), tuple("version", "REDIS_7_2"),
                        tuple("replicas", "1"), tuple("evictionPolicy", "allkeys-lru"));

        google.series.put("stats/memory/usage_ratio", List.of(decimal("", at("10:01:00"), 0.2, 0.4, 0.6, 0.2)));
        google.series.put("clients/connected", List.of(whole("", at("10:01:00"), 10, 20, 30, 10)));
        google.series.put("commands/calls", List.of(whole("\"cmd\":\"get\"", at("10:01:00"), 600, 6000, 12000, 600),
                whole("\"cmd\":\"set\"", at("10:01:00"), 0, 600, 600, 0)));
        List<Metric> metrics = redis.metrics(FakeGoogle.PROJECT, cache, MINUTES, MissingReason.NO_DATA);

        assertThat(metric(metrics, "memory").overall()).isCloseTo(50.0, within(1e-9));
        assertThat(metric(metrics, "clients").highestMinute()).isEqualTo(30.0);
        assertThat(metric(metrics, "commands").overall()).isCloseTo((6600 + 12600) / 2.0 / 60, within(1e-9));
        assertThat(metric(metrics, "commands").essential()).isTrue();
        assertThat(metric(metrics, "hitRatio").missing()).as("no line is no data").isEqualTo(MissingReason.NO_DATA);
        assertThat(google.asked).filteredOn(address -> address.contains("/timeSeries")).allSatisfy(address ->
                assertThat(address).contains("resource.type=\"redis_instance\"").contains("instance_id=\"projects/"
                        + FakeGoogle.PROJECT + "/locations/asia-southeast1/instances/parking-cache\""));
    }

    @Test
    @DisplayName("listing a project reads every page and keeps only plain names")
    void listing() {
        google.configurations.put("/v2/projects/" + FakeGoogle.PROJECT + "/locations/-/services", """
                {"services":[{"name":"projects/p/locations/asia-southeast1/services/parking-api"},
                 {"name":"projects/p/locations/us-central1/services/Bad Name"}],"nextPageToken":"two"}""");
        google.configurations.put("pageToken=two", """
                {"services":[{"name":"projects/p/locations/europe-west1/services/worker"}]}""");
        assertThat(cloudRun.list(FakeGoogle.PROJECT)).containsExactly(SERVICE,
                new MonitoredResource(ResourceType.CLOUD_RUN, "worker", "europe-west1"));

        google.configurations.put("/v1/projects/" + FakeGoogle.PROJECT + "/instances",
                "{\"items\":[{\"name\":\"parking-db\"},{\"name\":\"replica-1\"}]}");
        assertThat(cloudSql.list(FakeGoogle.PROJECT)).extracting(MonitoredResource::name)
                .containsExactly("parking-db", "replica-1");
    }

    @Test
    @DisplayName("the Cloud SQL instances that a service connects to are found in its configuration")
    void links() {
        google.configurations.put("/services/parking-api", """
                {"template":{"volumes":[{"name":"cloudsql","cloudSqlInstance":{"instances":
                 ["parking-project-1:asia-southeast1:parking-db","other-project:asia-southeast1:shared-db","bad"]}}]}}""");
        assertThat(cloudRun.links(FakeGoogle.PROJECT, SERVICE)).containsExactly(
                new DatabaseLink("parking-api", "parking-project-1", "parking-db"),
                new DatabaseLink("parking-api", "other-project", "shared-db"));
    }
}
