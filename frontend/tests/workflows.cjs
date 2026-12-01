const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const path = require('node:path');
require('node:fs').mkdirSync('test-results', { recursive: true });
(async () => {
  const browser = await chromium.launch({headless:true, ...(process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE } : {})});
  const page = await browser.newPage({viewport:{width:1440,height:1000}, reducedMotion:'reduce'});
  const errors = [];
  const uiErrors = [];
  const checks = [];
  page.on('pageerror', e => errors.push(e.message));
  page.on('console', m => { if(m.type()==='error') errors.push(m.text()); });
  await page.exposeFunction('recordUiError', message => uiErrors.push(message));
  await page.addInitScript(() => {
    addEventListener('DOMContentLoaded', () => {
      let last = '';
      new MutationObserver(() => {
        const message = document.querySelector('.message.error');
        if (message && message.textContent !== last) {
          last = message.textContent;
          window.recordUiError(last);
        }
      }).observe(document.body, { childList: true, subtree: true, attributes: true });
    });
  });
  const base = process.env.PLACEWISE_URL || 'http://localhost:8091/';
  async function ready() { await page.locator('#screen[aria-busy="false"]').waitFor(); await page.locator('#screen h1').waitFor(); }
  async function go(name) { await page.goto(base+'#'+name); await ready(); }
  async function noOverflow(name) {
    assert(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth+1),name+' overflows viewport');
  }
  try {
    await go('overview');
    await page.screenshot({path:path.resolve('test-results/overview-empty.png'),fullPage:true});
    if(await page.locator('#overview-samples').count()) {
      await page.locator('#overview-samples').click();
      await page.locator('.overview-table tbody tr').first().waitFor();
    }
    assert.equal(await page.locator('.overview-table tbody tr').count(),5);
    assert.equal(await page.locator('.stat-value').first().textContent(),'50');
    await page.screenshot({path:path.resolve('test-results/overview-desktop.png'),fullPage:true});
    checks.push('empty state and sample onboarding');
    const routes=['students','companies','eligibility','ranked','why-not','what-if','drive','reports','import'];
    for(const name of routes) {
      await go(name); await noOverflow(name);
      assert.equal(await page.locator('.nav-link[aria-current="page"]').getAttribute('data-screen'),name);
      assert.equal(await page.locator('#retry-screen').count(),0,name+' failed to load');
    }
    checks.push('all ten desktop screens');
    await go('students');
    await page.locator('#student-search').fill('zzzz-no-match');
    await page.locator('#student-clear').waitFor();
    await page.locator('#student-clear').click();
    await page.locator('.ledger tbody tr').first().waitFor();
    await page.locator('#student-add').click();
    assert(await page.locator('#record-dialog').evaluate(e=>e.open));
    for (const [name,value] of Object.entries({rollNo:'UIR001',name:'UI Review Student',branch:'CSE',semester:'7',cgpa:'8.5',activeBacklogs:'0',email:'ui@example.com'})) {
      await page.locator('#student-form [name="'+name+'"]').fill(value);
    }
    await page.locator('#student-form [type="submit"]').click();
    await page.locator('#record-dialog').waitFor({state:'detached'});
    await page.locator('#student-search').fill('UI Review');
    await page.locator('[data-edit="UIR001"]').waitFor();
    await page.locator('[data-edit="UIR001"]').click();
    await page.locator('#student-form [name="cgpa"]').fill('8.75');
    await page.locator('#student-form [type="submit"]').click();
    await page.locator('#record-dialog').waitFor({state:'detached'});
    await page.locator('td.num').filter({hasText:'8.75'}).waitFor();
    await page.locator('[data-delete="UIR001"]').click();
    await page.locator('[data-delete="UIR001"].confirm').click();
    await page.locator('#student-clear').waitFor();
    checks.push('student search, add, edit and confirmed delete');
    await page.locator('#student-add').click();
    await page.keyboard.press('Escape');
    await page.locator('#record-dialog').waitFor({state:'detached'});
    assert.equal(await page.evaluate(()=>document.activeElement.id),'student-add');
    checks.push('drawer focus and Escape dismissal');
    await go('companies');
    await page.locator('#company-add').click();
    for (const [name,value] of Object.entries({name:'UI Review Company',packageLpa:'8',seats:'2',minCgpa:'7',maxBacklogs:'0',branches:'CSE'})) {
      await page.locator('#company-form [name="'+name+'"]').fill(value);
    }
    await page.locator('#company-form [type="submit"]').click();
    await page.locator('#record-dialog').waitFor({state:'detached'});
    let companyRow=page.locator('tbody tr').filter({hasText:'UI Review Company'});
    await companyRow.getByRole('button',{name:'Edit',exact:true}).click();
    await page.locator('#company-form [name="seats"]').fill('3');
    await page.locator('#company-form [type="submit"]').click();
    await page.locator('#record-dialog').waitFor({state:'detached'});
    companyRow=page.locator('tbody tr').filter({hasText:'UI Review Company'});
    await companyRow.getByRole('button',{name:'Delete',exact:true}).click();
    await companyRow.getByRole('button',{name:'Click again',exact:true}).click();
    await companyRow.waitFor({state:'detached'});
    checks.push('company add, edit and confirmed delete');
    await go('eligibility');
    await page.locator('[data-mode="company"]').click();
    await page.locator('#pick-company').waitFor();
    await page.locator('.verdict-panel').first().waitFor();
    await page.locator('[data-mode="student"]').click();
    await page.locator('#pick-student').waitFor();
    await page.locator('.case-title').waitFor();
    await page.screenshot({path:path.resolve('test-results/eligibility-desktop.png'),fullPage:true});
    checks.push('eligibility in both modes');
    await go('ranked');
    await page.locator('#pick-company').selectOption({index:4});
    await page.locator('.rank-row').first().waitFor();
    if(await page.locator('#ranked-next').isEnabled()) {
      await page.locator('#ranked-next').click();
      await page.waitForFunction(()=>document.querySelector('.count')?.textContent.includes('Page 2'));
    }
    await page.locator('#ranked-cgpa').fill('10');
    await page.locator('#ranked-cgpa').press('Tab');
    await page.locator('#ranked-clear').waitFor();
    await page.locator('#ranked-clear').click();
    await page.locator('.rank-row').first().waitFor();
    checks.push('ranking filters, empty result recovery and pagination');
    await go('what-if');
    await page.locator('#increase').fill('1.25');
    await page.locator('#cleared').fill('2');
    await page.waitForFunction(()=>document.querySelector('#increase-out')?.textContent==='+1.25');
    await page.locator('#whatif-result .verdict-panel').first().waitFor();
    await page.locator('#what-if-reset').click();
    assert.equal(await page.locator('#increase-out').textContent(),'+0.00');
    checks.push('what-if slider updates and reset');
    await go('drive');
    await page.locator('#drive-form [type="submit"]').click();
    await page.locator('#drive-result .stamp.ok').waitFor();
    await page.locator('[data-tab="race"]').click();
    await page.locator('#race-form [type="submit"]').click();
    await page.locator('#race-result .capacity').first().waitFor();
    await page.locator('[data-tab="lifecycle"]').click();
    await page.locator('#lifecycle-run').click();
    await page.locator('.timeline-item').first().waitFor();
    await page.locator('[data-tab="drive"]').click();
    await page.locator('[name="source"][value="stored"]').check();
    await page.locator('#drive-form [type="submit"]').click();
    await page.locator('#drive-result .stamp.ok').waitFor();
    checks.push('generated and stored drives, race demo, thread lifecycle');
    await go('reports');
    for (const name of ['branch','eligible','ranked','overall']) {
      await page.locator('[data-report="'+name+'"]').click();
      await page.locator('#report-table .ledger').waitFor();
    }
    await page.locator('[data-export="students"]').click();
    await page.locator('.receipt').waitFor();
    checks.push('four reports and file export');
    await go('import');
    await page.locator('input[type="file"]').setInputFiles(path.resolve('../sample-data/students-with-errors.csv'));
    await page.locator('#upload-form [type="submit"]').click();
    await page.locator('#import-result .ledger').waitFor();
    checks.push('CSV upload and rejected row feedback');
    await go('overview');
    await page.locator('#shortcuts-open').click();
    assert.equal(await page.locator('#shortcut-list .shortcut-row').count(),10);
    await page.keyboard.press('Escape');
    await page.locator('#screen').focus();
    await page.keyboard.press('1');
    await page.locator('#student-table .ledger').waitFor();
    checks.push('keyboard shortcuts');
    for(const width of [390,768]) {
      await page.setViewportSize({width,height:900});
      for(const name of ['overview',...routes]) {
        await go(name); await noOverflow(name+' at '+width);
      }
      await go('overview');
      await page.screenshot({path:path.resolve('test-results/overview-'+width+'.png'),fullPage:true});
    }
    checks.push('all ten screens at 390px and 768px');
    assert.deepEqual(errors,[]);
    assert.deepEqual(uiErrors,[]);
    console.log(JSON.stringify({passed:checks, browserErrors:errors, uiErrors, screenshots:'frontend/test-results'},null,2));
  } catch(e) {
    await page.screenshot({path:path.resolve('test-results/browser-failure.png'),fullPage:true});
    console.error(JSON.stringify({passed:checks, browserErrors:errors, failure:e.stack},null,2));
    process.exitCode=1;
  } finally { await browser.close(); }
})();

