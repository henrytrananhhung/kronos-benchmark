// The scripts that turn the mock into the applications of the paid acceptance. They edit the mock's source as text, so a
// change of the mock can break them; this test finds that without Claude Code. Run: node --test integration-kit/test/
import assert from 'node:assert/strict';
import { cpSync, mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { after, before, describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { makeBare } from './acceptance/bare.mjs';
import { makeAuditVariant, makeVariant } from './acceptance/variant.mjs';

const MOCK = fileURLToPath(new URL('../../mock-app/src/main', import.meta.url));

/** Applies the script to a copy of the mock and returns the files of the result with their text. */
function apply(script) {
  const folder = mkdtempSync(path.join(os.tmpdir(), 'kronos-sources-'));
  after(() => rmSync(folder, { recursive: true, force: true }));
  cpSync(MOCK, folder, { recursive: true });
  script(folder);
  return new Map(readdirSync(folder, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile())
    .map((entry) => path.join(entry.parentPath, entry.name))
    .map((file) => [path.relative(folder, file).replaceAll('\\', '/'), readFileSync(file, 'utf8')]));
}

const named = (files, name) => {
  const found = [...files].filter(([file]) => path.posix.basename(file) === name);
  assert.equal(found.length, 1, `${name} exists once`);
  return found[0][1];
};
const mentions = (files, pattern) => [...files].filter(([, text]) => pattern.test(text)).map(([file]) => file);

/** The source is not compiled here, but a removed or moved class that is still imported shows. */
function importsExist(files) {
  const types = new Set([...files.keys()].filter((file) => file.endsWith('.java'))
    .map((file) => file.slice('java/'.length, -'.java'.length).replaceAll('/', '.')));
  assert.ok(types.size > 0);
  for (const [file, text] of files) {
    for (const [, type] of text.matchAll(/^import (?:static )?(com\.kronos\.[\w.]+);/gm)) {
      assert.ok([...types].some((known) => type === known || type.startsWith(known + '.')), `${file} imports ${type}`);
    }
  }
}

function endpoints(files) {
  return [...files.values()]
    .flatMap((text) => [...text.matchAll(/@(?:Get|Post|Put|Delete|Patch)Mapping\((?:path = )?"([^"]+)"/g)])
    .map(([, address]) => address)
    .sort();
}

const BUSINESS = ['/api/account', '/api/reservations', '/api/spaces', '/api/wallet/deposits'];

describe('the bare application', () => {
  let files;
  before(() => {
    files = apply(makeBare);
  });

  test('has the business APIs only', () => {
    assert.deepEqual(endpoints(files), BUSINESS);
    importsExist(files);
  });

  test('knows no management key, no management address and no second seed format', () => {
    assert.deepEqual(mentions(files, /management-?key|management-?open|management-?header|mock\.paths|Paths/i), []);
    assert.deepEqual(mentions(files, /\bCustom[A-Z]|custom-seed|both seed formats/), []);
  });

  test('keeps the internal services that a Seed, an Audit and a Cleanup endpoint need', () => {
    for (const name of ['SeedService.java', 'AuditReportService.java', 'CleanupService.java', 'SeedMapper.java']) named(files, name);
    assert.match(named(files, 'SeedMapper.java'), /SeedOrder toService\(SeedRequest request\);/);
    assert.match(named(files, 'SeedMapper.java'), /SeedResponse toStandard\(/);
  });

  test('has only the default profile', () => {
    assert.deepEqual([...files.keys()].filter((file) => file.endsWith('.yaml')), ['resources/application.yaml']);
  });
});

describe('the variant', () => {
  let files;
  before(() => {
    files = apply(makeVariant);
  });

  test('has no Audit endpoint and does not mention one', () => {
    assert.ok(!endpoints(files).some((address) => address.includes('audit')));
    assert.deepEqual(mentions(files, /audit/i), []);
    importsExist(files);
  });

  test('takes deposits as XML only', () => {
    assert.match(named(files, 'WalletController.java'), /consumes = MediaType\.APPLICATION_XML_VALUE/);
    assert.match(named(files, 'DepositRequest.java'), /@JacksonXmlRootElement/);
  });

  test('returns the spaces in pages', () => {
    assert.match(named(files, 'SpaceController.java'), /@RequestParam\(defaultValue = "0"\) int page/);
    assert.match(named(files, 'SpacesResponse.java'), /int totalPages/);
  });
});

describe('the variant whose Audit uses words of its own', () => {
  let files;
  let original;
  before(() => {
    files = apply(makeAuditVariant);
    original = apply(() => {});
  });

  test('reports an outcome, a type and a reason that Kronos does not know, everywhere', () => {
    assert.match(named(files, 'ManagementMapper.java'), /return success \? "SUCCESS" : "DECLINED";/);
    assert.match(named(files, 'ManagementMapper.java'), /return type == Job\.Type\.DEPOSIT \? "TOP_UP" : type\.name\(\);/);
    assert.match(named(files, 'BackgroundProcessor.java'), /"SPACE_ALREADY_RESERVED", "SPACE_OCCUPIED",/);
    assert.deepEqual(mentions(files, /"REJECTED"|"SPACE_TAKEN"/), []);
    const schema = JSON.parse(readFileSync(new URL('../../contract/schemas/management-api.schema.json', import.meta.url), 'utf8'));
    const { outcome, type } = schema.$defs.AuditOperation.properties;
    assert.ok(!outcome.enum.includes('DECLINED') && !type.enum.includes('TOP_UP'));
  });

  test('is otherwise the asynchronous mock', () => {
    const changed = [...files].filter(([file, text]) => original.get(file) !== text).map(([file]) => path.posix.basename(file));
    assert.deepEqual(changed.sort(), ['AuditReportService.java', 'BackgroundProcessor.java', 'ManagementMapper.java']);
    assert.equal(files.size, original.size);
    assert.ok(files.has('resources/application-async.yaml'));
    importsExist(files);
  });
});
