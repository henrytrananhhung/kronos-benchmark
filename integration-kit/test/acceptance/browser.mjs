// The participant's steps in the portal, in Chrome: import the file, enter the management key, save, and start the
// integration trial from the step "Integration trial". Playwright is not a dependency of this repository: give the folder
// of an installed playwright-core package in PLAYWRIGHT_CORE. Chrome is used through its channel.
import path from 'node:path';
import { pathToFileURL } from 'node:url';

export async function importAndStartTrial({ portal, file, id, key, startTrial }) {
  const core = process.env.PLAYWRIGHT_CORE;
  if (!core) throw new Error('Set PLAYWRIGHT_CORE to the folder of a playwright-core package');
  const { chromium } = await import(pathToFileURL(path.join(core, 'index.mjs')).href);
  const browser = await chromium.launch({ channel: 'chrome', headless: true });
  const out = { steps: [], problems: [], otherHosts: [], keyInPage: false, runId: null, obstacle: null };
  try {
    const page = await (await browser.newContext({ viewport: { width: 1440, height: 900 } })).newPage();
    const origin = new URL(portal).origin;
    page.on('console', (m) => ['error', 'warning'].includes(m.type()) && out.problems.push(m.text().slice(0, 200)));
    page.on('pageerror', (e) => out.problems.push('pageerror: ' + e.message));
    page.on('request', (r) => new URL(r.url()).origin !== origin && !r.url().startsWith('data:') && out.otherHosts.push(r.url()));

    await page.goto(portal + '/my-app');
    await page.getByLabel('Configuration file').setInputFiles(file);
    await page.waitForURL(/\/my-app\/setup\/connection/);
    out.steps.push('imported: ' + new URL(page.url()).pathname);
    const keyField = page.getByLabel('Management key', { exact: true });
    if (key && (await keyField.count()) > 0) {
      await keyField.fill(key);
      out.steps.push('key typed');
    } else {
      out.steps.push((await keyField.count()) > 0 ? 'key field shown, no key given' : 'no key field (managementAuth NONE)');
    }
    await page.getByRole('button', { name: 'Continue: Test data' }).click();
    await page.waitForURL(/\/my-app\/setup\/test-data/, { timeout: 15000 });
    out.steps.push('saved');
    out.keyInPage = Boolean(key) && (await page.content()).includes(key);
    if (!startTrial) return out;

    await page.goto(`${portal}/my-app/setup/trial?app=${encodeURIComponent(id)}`);
    const start = page.getByRole('button', { name: /Start (the|a new) trial/ });
    const warning = page.locator('kronos-message');
    await Promise.race([start.waitFor({ timeout: 15000 }), warning.first().waitFor({ timeout: 15000 })]).catch(() => {});
    if ((await start.count()) === 0) {
      out.obstacle = (await warning.allInnerTexts()).join(' | ').replace(/\s+/g, ' ').slice(0, 300) || 'no start button';
      return out;
    }
    await start.click();
    await page.waitForURL(/[?&]trial=/, { timeout: 20000 });
    out.runId = new URL(page.url()).searchParams.get('trial');
    out.steps.push('trial started from the page');
    return out;
  } finally {
    await browser.close();
  }
}
