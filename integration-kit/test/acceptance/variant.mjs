// Turns a copy of the mock's src/main into an application with capabilities that Kronos lacks or cannot use:
// no Audit endpoint (Missing), a deposit API that accepts only XML (Unsupported) and a board of spaces split into pages of at
// most 20 (Unsupported). The copy is never built; only its source is read. Every edit fails loudly when the mock changed.
import { existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import path from 'node:path';

export function makeVariant(srcMain) {
  const java = path.join(srcMain, 'java/com/kronos/benchmark/mock');
  const edit = (file, pairs) => {
    let text = readFileSync(file, 'utf8').replace(/\r\n/g, '\n');
    for (const [from, to] of pairs) {
      if (!text.includes(from)) throw new Error(`variant: "${from.slice(0, 60)}" not found in ${file}`);
      text = text.split(from).join(to);
    }
    writeFileSync(file, text);
  };
  for (const f of ['parking/controller/AuditController.java', 'parking/service/AuditReportService.java', 'parking/service/AuditService.java',
    'parking/dto/AuditPageResponse.java', 'parking/dto/AuditRequest.java', 'parking/dto/AuditStatusResponse.java',
    'parking/model/AccountFacts.java', 'parking/model/ChargeFacts.java']) {
    const file = path.join(java, f);
    if (!existsSync(file)) throw new Error('variant: missing ' + file);
    rmSync(file);
  }
  // The mapper of the management answers keeps the cleanup.
  const mapper = path.join(java, 'parking/mapper/ManagementMapper.java');
  const source = readFileSync(mapper, 'utf8').replace(/\r\n/g, '\n');
  const start = source.indexOf('    List<AuditPageResponse.Reservation> toReservations(');
  const end = source.indexOf('    /** The cleanup deletes everything');
  if (start < 0 || end < start) throw new Error('variant: the rows of the audit were not found in ' + mapper);
  writeFileSync(mapper, source.slice(0, start) + source.slice(end));
  edit(mapper, [
    ['import com.kronos.benchmark.mock.parking.dto.AuditPageResponse;\n', ''],
    ['import com.kronos.benchmark.mock.parking.model.AccountFacts;\nimport com.kronos.benchmark.mock.parking.model.ChargeFacts;\n', ''],
    ['import com.kronos.benchmark.mock.parking.model.Job;\nimport com.kronos.benchmark.mock.parking.model.Reservation;\n', ''],
    ['import java.util.List;\nimport org.mapstruct.IterableMapping;\n', ''],
    ['import org.mapstruct.Named;\n', ''],
    ['/** Answers of the management API: the rows of the audit, as the application has stored them, and the cleanup. */',
      '/** The answer of the cleanup. */'],
    ['@Mapper(config = MappingRules.class, uses = AccountFields.class)', '@Mapper(config = MappingRules.class)'],
  ]);
  // Faults that only the audit could show, each a comment line and a constant.
  const faults = path.join(java, 'parking/model/Fault.java');
  const lines = readFileSync(faults, 'utf8').replace(/\r\n/g, '\n').split('\n');
  const kept = lines.filter((line, i) => !(/audit/i.test(line) || (i > 0 && /\/\*\*.*audit/i.test(lines[i - 1]))
    || (/^\s*\/\*\*/.test(line) && /audit/i.test(lines[i + 1] ?? ''))));
  writeFileSync(faults, kept.join('\n'));
  edit(path.join(java, 'common/config/MockProperties.java'), [['@NotBlank String audit, ', '']]);
  edit(path.join(java, 'common/security/ManagementSecurity.java'), [['paths.audit(), ', ''],
    ['seed, audit and cleanup', 'seed and cleanup'], ['these three addresses', 'these two addresses']]);
  edit(path.join(srcMain, 'resources/application.yaml'), [['    audit: /api/audit\n', ''],
    ['seed, audit and cleanup', 'seed and cleanup'], ['three management endpoints', 'two management endpoints']]);
  edit(path.join(srcMain, 'resources/application-custom-seed.yaml'), [['    audit: /internal/benchmark/facts\n', '']]);
  edit(path.join(java, 'parking/dto/AcceptedResponse.java'), [['The audit reports its outcome under this ID.', 'Its outcome is stored under this ID.']]);
  edit(path.join(java, 'parking/model/Batch.java'), [['so the audit never sees one without the other', 'so nobody sees one without the other']]);
  edit(path.join(java, 'parking/model/Job.java'), [['connects the request with the audit', 'identifies the request'],
    ['The final outcome, as the audit reports it.', 'The final outcome.']]);
  // A plain application with the default profile only.
  for (const f of ['application-async.yaml', 'application-hybrid.yaml', 'application-no-auth.yaml', 'application-no-login.yaml']) {
    rmSync(path.join(srcMain, 'resources', f));
  }

  edit(path.join(java, 'parking/controller/WalletController.java'), [
    ['import org.springframework.http.ResponseEntity;', 'import org.springframework.http.MediaType;\nimport org.springframework.http.ResponseEntity;'],
    ['@PostMapping("/api/wallet/deposits")',
      '@PostMapping(path = "/api/wallet/deposits", consumes = MediaType.APPLICATION_XML_VALUE,\n            produces = MediaType.APPLICATION_XML_VALUE)'],
  ]);
  edit(path.join(java, 'parking/dto/DepositRequest.java'), [
    ['import java.math.BigDecimal;', 'import java.math.BigDecimal;\nimport tools.jackson.dataformat.xml.annotation.JacksonXmlRootElement;'],
    ['public record DepositRequest(', '/** The body is XML: <deposit><amount>25.00</amount></deposit>. */\n@JacksonXmlRootElement(localName = "deposit")\npublic record DepositRequest('],
  ]);

  edit(path.join(java, 'parking/dto/SpacesResponse.java'), [['public record SpacesResponse(LocalDate date, List<Space> spaces)',
    '/** One page of the board. Ask for the next page until page + 1 equals totalPages. */\npublic record SpacesResponse(LocalDate date, int page, int size, int totalPages, List<Space> spaces)']]);
  edit(path.join(java, 'parking/controller/SpaceController.java'), [
    ['import java.util.stream.IntStream;', 'import java.util.List;\nimport java.util.stream.IntStream;'],
    ['import org.springframework.web.bind.annotation.GetMapping;', 'import org.springframework.web.bind.annotation.GetMapping;\nimport org.springframework.web.bind.annotation.RequestParam;'],
    [`    public SpacesResponse spaces(@AuthenticationPrincipal Account account) {
        ReservationService.Board board = service.board(account);
        return new SpacesResponse(board.date(), IntStream.rangeClosed(1, properties.spaces())
                .mapToObj(id -> new SpacesResponse.Space(id, id, board.reservedSpaces().contains(id)))
                .toList());
    }`,
    `    public SpacesResponse spaces(@AuthenticationPrincipal Account account,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        ReservationService.Board board = service.board(account);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE));
        List<SpacesResponse.Space> all = IntStream.rangeClosed(1, properties.spaces())
                .mapToObj(id -> new SpacesResponse.Space(id, id, board.reservedSpaces().contains(id)))
                .toList();
        int from = Math.min(Math.max(page, 0) * pageSize, all.size());
        return new SpacesResponse(board.date(), page, pageSize, (all.size() + pageSize - 1) / pageSize,
                all.subList(from, Math.min(from + pageSize, all.size())));
    }`],
    ['class SpaceController {\n', 'class SpaceController {\n\n    private static final int MAX_PAGE = 20;\n'],
  ]);
}

/**
 * The asynchronous mock whose Audit exists, but reports accepted requests in words of its own (Unsupported): DECLINED for a
 * refusal and TOP_UP for a deposit, which Kronos refuses, and SPACE_OCCUPIED as the reason, which it would count as a refusal
 * that should not occur. The schema allows any text as a reason, so only the guide says so.
 */
export function makeAuditVariant(srcMain) {
  const java = path.join(srcMain, 'java/com/kronos/benchmark/mock/parking');
  for (const [name, from, to] of [
    ['mapper/ManagementMapper.java', 'return success ? "SUCCESS" : "REJECTED";', 'return success ? "SUCCESS" : "DECLINED";'],
    ['mapper/ManagementMapper.java', 'return type.name();', 'return type == Job.Type.DEPOSIT ? "TOP_UP" : type.name();'],
    ['service/AuditReportService.java', 'success ? "REJECTED" : "SUCCESS"', 'success ? "DECLINED" : "SUCCESS"'],
    ['service/BackgroundProcessor.java', '"SPACE_ALREADY_RESERVED", "SPACE_TAKEN",', '"SPACE_ALREADY_RESERVED", "SPACE_OCCUPIED",'],
  ]) {
    const file = path.join(java, name);
    const text = readFileSync(file, 'utf8');
    if (text.split(from).length !== 2) throw new Error(`variant: "${from}" is not exactly once in ${file}`);
    writeFileSync(file, text.replace(from, to));
  }
}
