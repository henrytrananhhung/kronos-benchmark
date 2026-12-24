// Kept test data (decision 100): a trial leaves its data in the application until somebody cleans it up, and until then the
// portal neither deletes the application nor starts a trial at the same address. Tested in ../cleanup.test.mjs.
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/**
 * Cleans up what the trials of this application kept, as a person does with "Clean up" in the portal. Data of any other
 * application is never touched, also when it is at the same address: that needs the consent of its owner.
 * @param api (method, path) => { status, json, text }, the portal
 * @returns the runs that were cleaned up, and why something is left, or null
 */
export async function cleanUpKept(api, applicationId, { attempts = 90, pauseMs = 2000 } = {}) {
  const kept = async () => {
    const answer = await api('GET', '/api/worker');
    if (!Array.isArray(answer.json?.pendingCleanups)) throw new Error(`GET /api/worker: HTTP ${answer.status}`);
    return answer.json.pendingCleanups.filter((p) => p.applicationId === applicationId);
  };
  const before = await kept();
  const runs = before.map((p) => p.runId);
  for (const id of runs) {
    const asked = await api('POST', `/api/runs/${id}/cleanup`);
    if (asked.status !== 202) return { runs: [], problem: `cleanup of ${id}: HTTP ${asked.status} ${asked.json?.message ?? asked.text}` };
  }
  let left = before;
  for (let i = 0; left.length && i < attempts; i++) {
    left = await kept();
    // CLEANING is still waiting for the worker. Any other state is the end of the attempt.
    if (left.length && left.every((p) => p.state !== 'CLEANING')) break;
    if (left.length) await sleep(pauseMs);
  }
  return { runs: runs.filter((id) => !left.some((p) => p.runId === id)),
    problem: left.length ? left.map((p) => `${p.runId} ${p.state}: ${p.problem ?? 'not removed in time'}`).join(' | ') : null };
}

/** Removes the application of an earlier case with its test data. Returns why that was not possible, or null. */
export async function removeApplication(api, applicationId, options) {
  const { problem } = await cleanUpKept(api, applicationId, options);
  if (problem) return problem;
  const deleted = await api('DELETE', '/api/applications/' + encodeURIComponent(applicationId));
  return [204, 404].includes(deleted.status) ? null : `HTTP ${deleted.status} ${deleted.json?.message ?? deleted.text}`;
}
