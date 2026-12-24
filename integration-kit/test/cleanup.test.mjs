// The cleanup of the paid acceptance, against a stand-in portal that keeps test data as Kronos does (decision 100). Without
// it, a repeated case finds the application of the case before. Run: node --test integration-kit/test/
import assert from 'node:assert/strict';
import { describe, test } from 'node:test';
import { cleanUpKept, removeApplication } from './acceptance/cleanup.mjs';

const QUICK = { attempts: 5, pauseMs: 1 };

/** A portal with kept runs. A cleanup needs `ticks` questions; `failing` runs end as FAILED; `refuse` answers the request. */
function portal(kept, { ticks = 1, failing = [], refuse = null, applications = ['mine'] } = {}) {
  const runs = new Map(kept.map(([runId, applicationId]) => [runId, { runId, applicationId, state: 'KEPT', problem: null, ticks }]));
  const calls = [];
  const answer = (status, json = null) => ({ status, json, text: json ? JSON.stringify(json) : '' });
  const api = async (method, path) => {
    calls.push(`${method} ${path}`);
    if (path === '/api/worker') {
      for (const run of [...runs.values()].filter((r) => r.state === 'CLEANING')) {
        if (run.ticks-- > 0) continue;
        if (failing.includes(run.runId)) Object.assign(run, { state: 'FAILED', problem: 'Cleanup answered 401' });
        else runs.delete(run.runId);
      }
      return answer(200, { pendingCleanups: [...runs.values()].map(({ runId, applicationId, state, problem }) => ({ runId, applicationId, state, problem })) });
    }
    const cleanup = /^\/api\/runs\/(.+)\/cleanup$/.exec(path);
    if (cleanup) {
      if (refuse) return answer(409, { message: refuse });
      runs.get(cleanup[1]).state = 'CLEANING';
      return answer(202, {});
    }
    const id = /^\/api\/applications\/(.+)$/.exec(path)[1];
    if (!applications.includes(id)) return answer(404, { message: 'not found' });
    return [...runs.values()].some((r) => r.applicationId === id)
      ? answer(409, { message: 'Test data of an earlier run is not removed yet' }) : answer(204);
  };
  return { api, calls, runs };
}

describe('kept test data of the acceptance', () => {
  test('is cleaned up before the application is deleted', async () => {
    const p = portal([['r1', 'mine']]);
    assert.equal(await removeApplication(p.api, 'mine', QUICK), null);
    assert.ok(p.calls.indexOf('POST /api/runs/r1/cleanup') < p.calls.indexOf('DELETE /api/applications/mine'));
  });

  test('is waited for until the worker has removed it', async () => {
    const p = portal([['r1', 'mine'], ['r2', 'mine']], { ticks: 3 });
    assert.deepEqual(await cleanUpKept(p.api, 'mine', QUICK), { runs: ['r1', 'r2'], problem: null });
    assert.equal(p.runs.size, 0);
  });

  test('of another application is never touched', async () => {
    const p = portal([['r1', 'theirs']]);
    assert.deepEqual(await cleanUpKept(p.api, 'mine', QUICK), { runs: [], problem: null });
    assert.ok(p.runs.has('r1'));
    assert.ok(!p.calls.some((c) => c.startsWith('POST')));
  });

  test('a cleanup that fails, is refused or takes too long is a problem, and nothing is deleted', async () => {
    const cases = [
      [portal([['r1', 'mine'], ['r2', 'mine']], { failing: ['r1'] }), /^r1 FAILED: Cleanup answered 401$/],
      [portal([['r1', 'mine']], { refuse: 'No worker is running' }), /HTTP 409 No worker is running/],
      [portal([['r1', 'mine']], { ticks: 100 }), /r1 CLEANING: not removed in time/],
    ];
    for (const [p, expected] of cases) {
      assert.match(await removeApplication(p.api, 'mine', QUICK), expected);
      assert.ok(!p.calls.some((c) => c.startsWith('DELETE')));
    }
  });

  test('an application that does not exist is fine, and a refused deletion is a problem', async () => {
    assert.equal(await removeApplication(portal([], { applications: [] }).api, 'mine', QUICK), null);
    const busy = async (method) => method === 'GET' ? { status: 200, json: { pendingCleanups: [] }, text: '' }
      : { status: 409, json: { message: 'A benchmark of this application is waiting or running' }, text: '' };
    assert.match(await removeApplication(busy, 'mine', QUICK), /HTTP 409 A benchmark/);
  });

  test('an answer without the list of kept data is an error, never "nothing left"', async () => {
    await assert.rejects(cleanUpKept(async () => ({ status: 200, json: {}, text: '{}' }), 'mine', QUICK), /GET \/api\/worker/);
  });
});
