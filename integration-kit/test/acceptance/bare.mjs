// Turns a copy of the mock's src/main into an application that has its parking logic and its internal test-data services,
// but no Seed, Audit or Cleanup endpoint and no management authentication: what /kronos:implement builds (decision 98).
// Only the default profile stays. Every edit fails loudly when the mock changed.
import { existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import path from 'node:path';

export function makeBare(srcMain) {
  const java = path.join(srcMain, 'java/com/kronos/benchmark/mock');
  const remove = (f) => {
    if (!existsSync(f)) throw new Error('bare: missing ' + f);
    rmSync(f);
  };
  const edit = (file, pairs) => {
    let text = readFileSync(file, 'utf8').replace(/\r\n/g, '\n');
    for (const [from, to] of pairs) {
      if (!text.includes(from)) throw new Error(`bare: "${from.slice(0, 60)}" not found in ${file}`);
      text = text.split(from).join(to);
    }
    writeFileSync(file, text);
  };
  /** Removes the text from the first piece up to the second one, which stays. */
  const cut = (file, from, until) => {
    const text = readFileSync(file, 'utf8').replace(/\r\n/g, '\n');
    const start = text.indexOf(from);
    const end = text.indexOf(until, start + from.length);
    if (start < 0 || end < 0) throw new Error(`bare: "${from.trim()}" not found in ${file}`);
    writeFileSync(file, text.slice(0, start) + text.slice(end));
  };
  for (const f of ['controller/SeedController.java', 'controller/AuditController.java', 'controller/CleanupController.java',
    'controller/CustomSeedController.java', 'controller/CustomBusinessController.java', 'security/ManagementKeyFilter.java',
    'dto/CustomClaimRequest.java', 'dto/CustomLotsResponse.java', 'dto/CustomResultResponse.java', 'dto/CustomSeedRequest.java',
    'dto/CustomSeedResponse.java', 'dto/CustomTopUpRequest.java']) remove(path.join(java, f));
  for (const f of ['application-async.yaml', 'application-hybrid.yaml', 'application-no-auth.yaml', 'application-no-login.yaml',
    'application-custom-seed.yaml']) remove(path.join(srcMain, 'resources', f));

  const mapper = path.join(java, 'mapper/SeedMapper.java');
  cut(mapper, '    @Mapping(target = "batchId", source = "batch")', '    default Instant toInstant(');
  cut(mapper, '    default CustomSeedResponse toCustom(', '    private static IntStream spaceIds(');
  edit(mapper, [
    ['import com.kronos.benchmark.mock.dto.CustomSeedRequest;\nimport com.kronos.benchmark.mock.dto.CustomSeedResponse;\n', ''],
    ['/** Translates both seed formats to the same service call. The answers hand out login tokens, so they stay written out. */',
      '/** Translates the seed format to the service call. The answers hand out login tokens, so they stay written out. */'],
  ]);

  edit(path.join(java, 'service/SeedService.java'), [['/** What both seed formats ask for. */', '/** What a seed asks for. */']]);
  edit(path.join(java, 'config/SecurityConfiguration.java'), [
    ['import com.kronos.benchmark.mock.security.ManagementKeyFilter;\n', ''],
    ['/** Two separate logins: the management key for seed, audit and cleanup, and user tokens for the business APIs. */',
      '/** User tokens for the business APIs. */'],
    [`    @Bean
    @Order(1)
    SecurityFilterChain managementChain(HttpSecurity http, MockProperties properties) throws Exception {
        MockProperties.Paths paths = properties.paths();
        stateless(http.securityMatcher(paths.seed(), paths.audit(), paths.cleanup()),
                HttpServletResponse.SC_UNAUTHORIZED);
        if (properties.managementOpen()) {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll()).build();
        }
        return http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
                .addFilterBefore(new ManagementKeyFilter(properties), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

`, ''],
  ]);
  edit(path.join(java, 'config/MockProperties.java'), [
    ['import jakarta.validation.Valid;\nimport jakarta.validation.constraints.AssertTrue;\n', ''],
    ['        String managementKey,\n        boolean managementOpen,\n        String managementHeader,\n        @NotNull @Valid Paths paths,\n', ''],
    ['    public record Paths(@NotBlank String seed, @NotBlank String audit, @NotBlank String cleanup) {\n    }\n\n', ''],
    [`    /** An open mock has to be chosen. Without that choice, a missing key stops the start. */
    @AssertTrue(message = "Set MOCK_MANAGEMENT_KEY")
    public boolean isManagementProtected() {
        return managementOpen || managementKey != null && !managementKey.isBlank();
    }

`, ''],
    ['/** Leaves out the key and the token. */', '/** Leaves out the token. */'],
  ]);
  edit(path.join(srcMain, 'resources/application.yaml'), [[`  # Set it with the environment variable MOCK_MANAGEMENT_KEY. The application does not start without a key.
  management-key: ""
  # true: seed, audit and cleanup need no key (managementAuth NONE). Only for an isolated test environment.
  management-open: false
  # Empty: the key is sent as a bearer token. Otherwise the name of an API key header.
  management-header: ""
  # Addresses of the three management endpoints.
  paths:
    seed: /api/seed
    audit: /api/audit
    cleanup: /api/cleanup
`, '']]);
}
