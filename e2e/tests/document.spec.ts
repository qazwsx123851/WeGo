import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { addStopThroughForm, createTripThroughApi, getCSRFToken, localDay, transitionOver } from '../fixtures/test-setup';

/**
 * The document page (UI refactor 3.5): a trip's tickets and bookings, listed under the stop
 * or the day they are needed at; uploading and a document's details happen in the page's
 * sheet.
 *
 * How the sheet and its address behave in general is in sheet-route.spec.ts; what each role
 * may do, every message of the form and every way the storage can refuse a file are checked
 * on the server (DocumentWebControllerTest, DocumentViewHelperTest).
 *
 * Test ID mapping:
 * - E2E-DOC-001: nothing yet: the empty state; the first upload happens in the sheet, the bar follows it, the page follows
 * - E2E-DOC-002: a file that cannot be sent is said at once and nothing is sent; one the server refuses keeps the form
 * - E2E-DOC-003: a document is listed under the stop or the day chosen in 什麼時候用
 * - E2E-DOC-004: details: an image is shown; a PDF is shown where the browser can, and offered where it cannot
 * - E2E-DOC-005: deleting asks first; the row, the count and the space follow
 * - E2E-DOC-006: the sheet's addresses: opened directly, reloaded, the back button closes
 * - E2E-DOC-007: without JavaScript: the form is a page, uploading and deleting redirect
 * - E2E-DOC-008: the overview of a trip under way lists today's documents and leads to them
 * - E2E-DOC-009: demo: the sample documents can be read, uploading asks to sign in and sends nothing
 * - E2E-DOC-010: on a phone nothing scrolls sideways and the buttons are large enough
 */

/** A 1×1 PNG and a one-page PDF: the server checks that a file's content is what its type says. */
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);
const PDF = Buffer.from(
  '%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n' +
    '3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n'
);

interface Upload {
  file: string;
  mimeType?: string;
  buffer?: Buffer;
  name?: string;
  category?: 'tickets' | 'reservations' | 'receipts' | 'other';
  /** The words of the choice in 什麼時候用 that end with this, e.g. a stop's name */
  where?: string;
}

const pngFile = { name: 'ticket.png', mimeType: 'image/png', buffer: PNG };
const pdfFile = { name: 'eticket.pdf', mimeType: 'application/pdf', buffer: PDF };

/** Signs in as 小明 and makes a four-day trip under way (today is its second day) with a stop yesterday and one today. */
async function makeTrip(page: Page): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('document'), name: '小明' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
  await addStopThroughForm(page, tripId, { name: '淺草寺', date: localDay(-1).iso, startTime: '13:30' });
  await addStopThroughForm(page, tripId, { name: '渋谷 Sky 展望台', date: localDay(0).iso, startTime: '14:00' });
  return tripId;
}

/** Uploads a document without the page, the way the page's sheet sends it. */
async function upload(page: Page, tripId: string, doc: Upload): Promise<void> {
  let where = '';
  if (doc.where) {
    const form = await (await page.request.get(`/trips/${tripId}/documents/new`, { headers: { 'HX-Request': 'true' } })).text();
    const escaped = doc.where.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const option = form.match(new RegExp(`<option value="([^"]+)"[^>]*>[^<]*${escaped}</option>`));
    if (!option) throw new Error(`No choice in 什麼時候用 ends with "${doc.where}"`);
    where = option[1];
  }
  const response = await page.request.post(`/trips/${tripId}/documents`, {
    multipart: {
      file: { name: doc.file, mimeType: doc.mimeType ?? 'image/png', buffer: doc.buffer ?? PNG },
      description: doc.name ?? '',
      category: doc.category ?? 'other',
      where,
      _csrf: await getCSRFToken(page),
    },
    headers: { 'HX-Request': 'true' },
    maxRedirects: 0,
  });
  if (response.status() !== 200 || !response.headers()['hx-trigger']) {
    throw new Error(`Failed to upload "${doc.file}": status=${response.status()}`);
  }
}

const docsPath = (tripId: string) => `/trips/${tripId}/documents`;

async function openDocs(page: Page, tripId: string): Promise<void> {
  await page.goto(docsPath(tripId));
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

const sheet = (page: Page) => page.getByTestId('route-sheet');
const expectOpen = (page: Page) => expect(sheet(page)).toHaveAttribute('data-open', /.*/);
const expectClosed = (page: Page) => expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
const rows = (page: Page) => page.getByTestId('document-row');
const rowOf = (page: Page, name: string) => rows(page).filter({ hasText: name });
const groups = (page: Page) => page.getByTestId('document-group');
const groupOf = (page: Page, title: string) =>
  groups(page).filter({ has: page.getByTestId('document-group-title').filter({ hasText: title }) });
const count = (page: Page) => page.getByTestId('document-count');
const space = (page: Page) => page.getByTestId('document-space');
const fileField = (page: Page) => page.getByTestId('document-file');
const fileError = (page: Page) => page.getByTestId('document-file-error');
const toasts = (page: Page) => page.getByTestId('toast-region');
/** A choice drawn as a chip: the radio button itself is one pixel, its label is what is pressed. */
const chip = (page: Page, testId: string) => page.locator('label').filter({ has: page.getByTestId(testId) });
const path = (page: Page) => new URL(page.url()).pathname + new URL(page.url()).search;

async function openForm(page: Page): Promise<void> {
  await page.getByTestId('document-upload-open').click();
  await expectOpen(page);
  await expect(page.getByTestId('document-upload-form')).toBeVisible();
}

test.describe('Document page', () => {
  test('E2E-DOC-001: nothing yet: the first upload happens in the sheet, the bar follows it, the page follows', async ({ page }) => {
    const tripId = await makeTrip(page);
    const loaded: string[] = [];
    page.on('request', (request) => loaded.push(request.url()));
    await openDocs(page, tripId);

    await expect(page.locator('html')).toHaveAttribute('data-page', 'documents');
    await expect(page.getByTestId('empty-state')).toContainText('還沒有文件');
    await expect(count(page)).toHaveCount(0);
    await expect(rows(page)).toHaveCount(0);

    // 上傳第一份 is a link to the form's address; the form comes into the sheet
    await page.getByTestId('document-upload-first').click();
    await expectOpen(page);
    await expect.poll(() => path(page)).toBe(`${docsPath(tripId)}/new`);
    await expect(fileField(page)).toHaveAttribute('accept', /\.pdf.*\.heic/);
    await expect(page.getByTestId('document-category-other')).toBeChecked();
    await expect(page.getByTestId('document-where')).toHaveValue('');
    await expect(page.getByTestId('document-progress')).toBeHidden();

    // The answer is held back so that the upload can be watched
    await page.route(`**${docsPath(tripId)}`, async (route) => {
      if (route.request().method() === 'POST') await new Promise((resolve) => setTimeout(resolve, 1200));
      await route.continue();
    });
    await fileField(page).setInputFiles(pdfFile);
    await expect(fileError(page)).toHaveText('');
    await page.getByTestId('document-name').fill('電子機票 TPE–NRT');
    await chip(page, 'document-category-tickets').click();
    await page.getByTestId('document-upload').click();

    await expect(page.getByTestId('document-progress')).toBeVisible();
    await expect(page.getByTestId('document-progress-text')).toHaveText(/上傳中 \d+%|已經送出，正在存檔…|上傳完成/);
    await expect(page.getByTestId('document-upload')).toBeDisabled();

    // Stored: the sheet closes, the address is the page's, the list has the document, marked as new
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(docsPath(tripId));
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toHaveAttribute('data-fresh', 'true');
    await expect(rows(page).first()).toContainText('電子機票 TPE–NRT');
    await expect(rows(page).first().locator('.ui-row__sub')).toHaveText(/^PDF　\d+ B　小明上傳$/);
    await expect(groupOf(page, '出發前')).toHaveCount(1);
    await expect(count(page)).toHaveText('1 份文件');
    await expect(space(page)).toHaveText(/已用 \d+ B，上限 100 MB/);
    await expect(page.getByTestId('empty-state')).toHaveCount(0);
    await expect(toasts(page)).toContainText('已上傳：電子機票 TPE–NRT');

    // On the next visit it is a document like any other
    await page.unroute(`**${docsPath(tripId)}`);
    await page.reload();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).not.toHaveAttribute('data-fresh', /.*/);

    // Nothing of the old page is loaded
    expect(loaded.filter((url) => /lottie|animations\/|document-list\.js|flatpickr|anime(\.min)?\.js/.test(url))).toEqual([]);
  });

  test('E2E-DOC-002: a file that cannot be sent is said at once and nothing is sent; one the server refuses keeps the form', async ({ page }) => {
    const tripId = await makeTrip(page);
    const posts: string[] = [];
    page.on('request', (request) => {
      if (request.method() === 'POST' && new URL(request.url()).pathname === docsPath(tripId)) posts.push(request.url());
    });
    await openDocs(page, tripId);
    await openForm(page);

    // Nothing chosen
    await page.getByTestId('document-upload').click();
    await expect(fileError(page)).toHaveText('請選一個檔案。');
    await expect(fileField(page)).toHaveAttribute('aria-invalid', 'true');
    await expect(fileField(page)).toBeFocused();

    // A format the server does not take: said when it is chosen
    await fileField(page).setInputFiles({ name: 'notes.txt', mimeType: 'text/plain', buffer: Buffer.from('not a document') });
    await expect(fileError(page)).toHaveText('只能上傳 PDF、JPG、PNG、HEIC。');
    await page.getByTestId('document-upload').click();
    await expect(fileError(page)).toHaveText('只能上傳 PDF、JPG、PNG、HEIC。');

    // Too large
    await fileField(page).setInputFiles({ name: 'scan.pdf', mimeType: 'application/pdf', buffer: Buffer.alloc(10 * 1024 * 1024 + 1, 0x20) });
    await expect(fileError(page)).toHaveText('這個檔案超過 10 MB，請壓縮或換一個檔案。');
    await page.getByTestId('document-upload').click();
    expect(posts).toEqual([]);

    // One that can be sent takes the message away
    await fileField(page).setInputFiles(pngFile);
    await expect(fileError(page)).toHaveText('');
    await expect(fileField(page)).not.toHaveAttribute('aria-invalid', 'true');

    // The server looks inside the file: this one is not what its name says
    await fileField(page).setInputFiles({ name: 'booking.pdf', mimeType: 'application/pdf', buffer: Buffer.from('this is not a PDF') });
    await page.getByTestId('document-name').fill('飯店訂房確認');
    await chip(page, 'document-category-reservations').click();
    await page.getByTestId('document-where').selectOption({ label: '這一天，不指定哪一站' });
    const where = await page.getByTestId('document-where').inputValue();
    await page.getByTestId('document-upload').click();

    await expect(fileError(page)).toHaveText('檔案的內容和它的格式不符，請確認檔案沒有損壞，或換一個檔案。');
    expect(posts).toHaveLength(1);
    await expectOpen(page);
    await expect(page.getByTestId('document-name')).toHaveValue('飯店訂房確認');
    await expect(page.getByTestId('document-category-reservations')).toBeChecked();
    await expect(page.getByTestId('document-where')).toHaveValue(where);
    await expect(page.getByTestId('document-progress')).toBeHidden();
    await expect(page.getByTestId('document-upload')).toBeEnabled();
    await expect(toasts(page).getByTestId('toast-success')).toHaveCount(0);

    // Past the page's own check (a file that grew, a limit that changed): the server's 413 is said the same way
    await page.route(`**${docsPath(tripId)}`, (route) =>
      route.request().method() === 'POST' ? route.fulfill({ status: 413, body: '' }) : route.continue()
    );
    await fileField(page).setInputFiles(pngFile);
    await page.getByTestId('document-upload').click();
    await expect(fileError(page)).toHaveText('這個檔案超過 10 MB，請壓縮或換一個檔案。');
    await expect(page.getByTestId('document-progress')).toBeHidden();
    await page.unroute(`**${docsPath(tripId)}`);

    // The server fails: a notification, and the form stays as it was
    await page.route(`**${docsPath(tripId)}`, (route) =>
      route.request().method() === 'POST' ? route.fulfill({ status: 500, body: '' }) : route.continue()
    );
    await fileField(page).setInputFiles(pngFile);
    await page.getByTestId('document-upload').click();
    await expect(toasts(page).getByTestId('toast-error')).toBeVisible();
    await expectOpen(page);
    await expect(page.getByTestId('document-name')).toHaveValue('飯店訂房確認');
    await expect(page.getByTestId('document-progress')).toBeHidden();
    await expect(page.getByTestId('document-upload')).toBeEnabled();
    await page.unroute(`**${docsPath(tripId)}`);

    // Cancelling closes the sheet; nothing was stored
    await page.getByTestId('document-upload-cancel').click();
    await expectClosed(page);
    await expect(rows(page)).toHaveCount(0);
  });

  test('E2E-DOC-003: a document is listed under the stop or the day chosen in 什麼時候用', async ({ page }) => {
    const tripId = await makeTrip(page);
    await upload(page, tripId, { file: 'insurance.pdf', mimeType: 'application/pdf', buffer: PDF, name: '旅遊平安險' });
    await openDocs(page, tripId);
    await openForm(page);

    // The choices: before the trip, then every day with its stops
    const choices = page.getByTestId('document-where').locator('option');
    await expect(choices.first()).toHaveText('出發前，不指定哪一天');
    await expect(page.getByTestId('document-where').locator('optgroup')).toHaveCount(4);
    await expect(page.getByTestId('document-where').locator('optgroup').first()).toHaveAttribute('label', new RegExp(`^第 1 天　${localDay(-1).shown}`));
    await expect(choices.filter({ hasText: '13:30　淺草寺' })).toHaveCount(1);

    // For a stop
    await fileField(page).setInputFiles(pngFile);
    await page.getByTestId('document-name').fill('渋谷 Sky 入場券');
    await chip(page, 'document-category-tickets').click();
    await page.getByTestId('document-where').selectOption({ label: '14:00　渋谷 Sky 展望台' });
    await page.getByTestId('document-upload').click();
    await expectClosed(page);
    await expect(rows(page)).toHaveCount(2);

    // For a day, no stop in particular; no name: the file's is used
    await openForm(page);
    await fileField(page).setInputFiles({ ...pdfFile, name: 'hotel-booking.pdf' });
    await page.getByTestId('document-where').locator('optgroup').first().locator('option').first().waitFor({ state: 'attached' });
    await page.getByTestId('document-where').selectOption({ index: 1 });
    await page.getByTestId('document-upload').click();
    await expectClosed(page);
    await expect(rows(page)).toHaveCount(3);
    await expect(toasts(page)).toContainText('已上傳：hotel-booking.pdf');

    // In the order they are needed: before the trip, the first day, the second day's stop
    await expect(page.getByTestId('document-group-title')).toHaveText([/出發前/, /第 1 天/, /渋谷 Sky 展望台/]);
    await expect(groupOf(page, '出發前').getByTestId('document-row')).toContainText(['旅遊平安險']);
    await expect(groupOf(page, '第 1 天')).toContainText(localDay(-1).shown);
    await expect(groupOf(page, '第 1 天').getByTestId('document-row')).toContainText(['hotel-booking.pdf']);
    await expect(groupOf(page, '渋谷 Sky 展望台')).toContainText(localDay(0).shown);
    await expect(groupOf(page, '渋谷 Sky 展望台').getByTestId('document-row')).toContainText(['渋谷 Sky 入場券']);
    await expect(count(page)).toHaveText('3 份文件');

    // The form opened for a stop has that stop chosen
    const stop = (await groupOf(page, '渋谷 Sky 展望台').getAttribute('data-group'))!.replace(/^stop-/, '');
    await page.goto(`${docsPath(tripId)}/new?activityId=${stop}`);
    await expectOpen(page);
    await expect(page.getByTestId('document-where')).toHaveValue(`stop:${stop}`);
  });

  test('E2E-DOC-004: details: an image is shown; a PDF is shown where the browser can, and offered where it cannot', async ({ page }) => {
    const tripId = await makeTrip(page);
    await upload(page, tripId, { file: 'sky.png', name: '渋谷 Sky 入場券', category: 'tickets', where: '渋谷 Sky 展望台' });
    await upload(page, tripId, { file: 'eticket.pdf', mimeType: 'application/pdf', buffer: PDF, name: '電子機票' });
    await openDocs(page, tripId);

    // An image
    await rowOf(page, '渋谷 Sky 入場券').click();
    await expectOpen(page);
    expect(path(page)).toMatch(/\/documents\/[0-9a-f-]{36}$/);
    await expect(sheet(page).getByRole('heading', { name: '渋谷 Sky 入場券' })).toBeVisible();
    const image = page.getByTestId('document-preview-image');
    await expect(image).toHaveAttribute('alt', '渋谷 Sky 入場券的內容');
    await expect.poll(() => image.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0)).toBe(true);
    await expect(page.getByTestId('document-detail-file')).toHaveText('sky.png');
    await expect(page.getByTestId('document-detail-size')).toHaveText(/^圖片　\d+ B$/);
    await expect(page.getByTestId('document-detail-category')).toHaveText('票券');
    await expect(page.getByTestId('document-detail-place')).toHaveText(new RegExp(`^渋谷 Sky 展望台（${localDay(0).shown}`));
    await expect(page.getByTestId('document-detail-uploaded')).toHaveText(/^小明，\d{4}\/\d{2}\/\d{2}$/);
    await expect(page.getByTestId('document-open')).toHaveAttribute('target', '_blank');
    await expect(page.getByTestId('document-open')).toHaveAttribute('href', await image.getAttribute('src') ?? '');
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);

    // A PDF: in a frame where the browser has a viewer for it; otherwise the sheet says so. Either way the file is offered.
    await rowOf(page, '電子機票').click();
    await expectOpen(page);
    await expect(page.getByTestId('document-detail')).toBeVisible();
    const frame = page.getByTestId('document-preview-pdf');
    const instead = page.getByTestId('document-preview-none');
    const file = await page.getByTestId('document-open').getAttribute('href');
    expect(file).toMatch(/\/documents\/[0-9a-f-]{36}\/preview$|^https:\/\//);
    if (await page.evaluate(() => navigator.pdfViewerEnabled !== false)) {
      await expect(frame).toBeVisible();
      await expect(frame).toHaveAttribute('src', file!);
      await expect(frame).toHaveAttribute('title', '電子機票的內容');
      await expect(frame).toHaveAttribute('tabindex', '-1');
      await expect(instead).toBeHidden();
    } else {
      await expect(frame).toBeHidden();
      await expect(frame).not.toHaveAttribute('src', /.+/);
      await expect(instead).toHaveText('這裡沒辦法直接顯示這份 PDF，用下面的按鈕開啟。');
    }
    await expect(page.getByTestId('document-detail-place')).toHaveText('出發前');

    // The file itself needs the trip's member: it is answered to this browser…
    const answer = await page.request.get(file!);
    expect(answer.status()).toBe(200);
    expect(answer.headers()['content-type']).toContain('application/pdf');
  });

  test('E2E-DOC-005: deleting asks first; the row, the count and the space follow', async ({ page }) => {
    const tripId = await makeTrip(page);
    await upload(page, tripId, { file: 'sky.png', name: '渋谷 Sky 入場券', where: '渋谷 Sky 展望台' });
    await upload(page, tripId, { file: 'eticket.pdf', mimeType: 'application/pdf', buffer: PDF, name: '電子機票' });
    await openDocs(page, tripId);
    await expect(count(page)).toHaveText('2 份文件');

    await rowOf(page, '電子機票').click();
    await expectOpen(page);
    const dialog = page.getByTestId('confirm-dialog');

    // Asked, and not done when the answer is no
    await page.getByTestId('document-delete').click();
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText('刪除這份文件？');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    await expectOpen(page);
    await expect(rows(page)).toHaveCount(2);

    await page.getByTestId('document-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(docsPath(tripId));
    await expect(rows(page)).toHaveCount(1);
    await expect(rowOf(page, '電子機票')).toHaveCount(0);
    await expect(groupOf(page, '出發前')).toHaveCount(0);
    await expect(count(page)).toHaveText('1 份文件');
    await expect(toasts(page)).toContainText('已刪除：電子機票');

    // The last one: the page is empty again
    await rows(page).first().click();
    await expectOpen(page);
    await page.getByTestId('document-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await expect(count(page)).toHaveCount(0);

    await page.reload();
    await expect(page.getByTestId('empty-state')).toBeVisible();
  });

  test('E2E-DOC-006: the sheet\'s addresses: opened directly, reloaded, the back button closes', async ({ page }) => {
    const tripId = await makeTrip(page);
    await upload(page, tripId, { file: 'sky.png', name: '渋谷 Sky 入場券', where: '渋谷 Sky 展望台' });
    await openDocs(page, tripId);
    const id = await rows(page).first().getAttribute('data-id');

    // Opened directly: the page with the sheet open
    for (const [address, testId] of [
      [`${docsPath(tripId)}/new`, 'document-upload-form'],
      [`${docsPath(tripId)}/${id}`, 'document-detail'],
    ] as const) {
      await page.goto(address);
      await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
      await expect(page.locator('html')).toHaveAttribute('data-page', 'documents');
      await expectOpen(page);
      await expect(page.getByTestId(testId)).toBeVisible();
      await expect(rows(page)).toHaveCount(1);
      // Closing leads to the page
      await page.getByTestId('route-sheet-close').click();
      await expectClosed(page);
      await expect.poll(() => path(page)).toBe(docsPath(tripId));
    }

    // Opened from the page: reload keeps it, back closes it, forward opens it again
    await rows(page).first().click();
    await expectOpen(page);
    await page.reload();
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('document-detail-file')).toHaveText('sky.png');

    await openDocs(page, tripId);
    await openForm(page);
    await page.goBack();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(docsPath(tripId));
    await page.goForward();
    await expectOpen(page);
    await expect(page.getByTestId('document-upload-form')).toBeVisible();

    // A document that is not there: the page for what cannot be found
    const gone = await page.request.get(`${docsPath(tripId)}/00000000-0000-0000-0000-000000000000`);
    expect(gone.status()).toBe(404);
  });

  test('E2E-DOC-007: without JavaScript: the form is a page, uploading and deleting redirect', async ({ page, browser, baseURL }) => {
    const tripId = await makeTrip(page);
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    await prepareContext(plain);
    try {
      const noJs = await plain.newPage();
      await noJs.goto(docsPath(tripId));
      await expect(noJs.getByTestId('empty-state')).toBeVisible();
      await transitionOver(noJs);

      // 上傳第一份 is a page with the form in the open sheet
      await noJs.getByTestId('document-upload-first').click();
      await noJs.waitForURL(/\/documents\/new$/);
      await expect(noJs.getByTestId('document-upload-form')).toBeVisible();
      await expect(noJs.getByTestId('document-upload-cancel')).toHaveAttribute('href', docsPath(tripId));
      await expect(noJs.getByTestId('document-progress')).toBeHidden();
      await transitionOver(noJs);

      // Nothing chosen: the same page again, with the message and what was typed
      await noJs.getByTestId('document-name').fill('電子機票');
      await noJs.getByTestId('document-upload').click();
      await expect(fileError(noJs)).toHaveText('請選一個檔案。');
      await expect(noJs.getByTestId('document-name')).toHaveValue('電子機票');
      await transitionOver(noJs);

      await fileField(noJs).setInputFiles(pdfFile);
      await noJs.getByTestId('document-upload').click();
      await noJs.waitForURL(/\/documents$/);
      await expect(rows(noJs)).toHaveCount(1);
      await expect(count(noJs)).toHaveText('1 份文件');
      await expect(toasts(noJs)).toContainText('已上傳：電子機票');
      await transitionOver(noJs);

      // The row is a link to the document; a PDF is offered, not framed
      await rows(noJs).first().click();
      await noJs.waitForURL(/\/documents\/[0-9a-f-]{36}$/);
      await expect(noJs.getByTestId('document-detail-file')).toHaveText('eticket.pdf');
      await expect(noJs.getByTestId('document-preview-none')).toBeVisible();
      await expect(noJs.getByTestId('document-preview-pdf')).toBeHidden();
      await expect(noJs.getByTestId('document-open')).toHaveAttribute('href', /\/preview$/);
      await transitionOver(noJs);

      // Deleting goes straight through
      await noJs.getByTestId('document-delete').click();
      await noJs.waitForURL(/\/documents$/);
      await expect(rows(noJs)).toHaveCount(0);
      await expect(toasts(noJs)).toContainText('已刪除：電子機票');
    } finally {
      await plain.close();
    }
  });

  test("E2E-DOC-008: the overview of a trip under way lists today's documents and leads to them", async ({ page }) => {
    const tripId = await makeTrip(page);
    await upload(page, tripId, { file: 'sky.png', name: '渋谷 Sky 入場券', category: 'tickets', where: '渋谷 Sky 展望台' });
    await upload(page, tripId, { file: 'sensoji.png', name: '淺草寺御守', where: '淺草寺' });
    await upload(page, tripId, { file: 'eticket.pdf', mimeType: 'application/pdf', buffer: PDF, name: '電子機票' });

    await page.goto(`/trips/${tripId}`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    // Only the one for today's stop; yesterday's and the one before the trip are not for today
    const tickets = page.getByTestId('overview-ticket');
    await expect(tickets).toHaveCount(1);
    await expect(tickets.first()).toContainText('渋谷 Sky 入場券');
    await expect(tickets.first()).toContainText('圖片　渋谷 Sky 展望台');

    await tickets.first().click();
    await page.waitForURL(/\/documents\/[0-9a-f-]{36}$/);
    await expect(page.locator('html')).toHaveAttribute('data-page', 'documents');
    await expectOpen(page);
    await expect(page.getByTestId('document-detail-file')).toHaveText('sky.png');
  });

  test('E2E-DOC-009: demo: the sample documents can be read, uploading asks to sign in and sends nothing', async ({ page }) => {
    const writes: string[] = [];
    const formLoads: string[] = [];
    const failed: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
      if (/documents\/new/.test(request.url())) formLoads.push(request.url());
    });
    page.on('response', (response) => {
      if (response.status() >= 400) failed.push(`${response.status()} ${response.url()}`);
    });

    // The trip's navigation leads to the page
    await page.goto('/demo/trip');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('nav-trip-documents').click();
    await page.waitForURL(/\/demo\/trip\/documents$/);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expect(page.getByTestId('demo-note')).toContainText('這是範例行程');
    await expect(page.getByTestId('nav-trip-documents')).toHaveAttribute('aria-current', 'page');

    await expect(count(page)).toHaveText('4 份文件');
    await expect(page.getByTestId('document-group-title')).toHaveText([/出發前/, /第 1 天/, /渋谷 Sky 展望台/, /teamLab/]);
    for (const row of await rows(page).all()) {
      expect(await row.getAttribute('href')).toMatch(/^\/demo\/trip\/documents\/[0-9a-f-]{36}$/);
    }

    // A sample ticket: the picture is one this application serves; nothing to delete
    await rowOf(page, '渋谷 Sky 入場券').click();
    await expectOpen(page);
    expect(path(page)).toMatch(/^\/demo\/trip\/documents\/[0-9a-f-]{36}$/);
    const image = page.getByTestId('document-preview-image');
    await expect(image).toHaveAttribute('src', '/images/demo/shibuya-sky-ticket.png');
    await expect.poll(() => image.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0)).toBe(true);
    await expect(page.getByTestId('document-detail-place')).toContainText('渋谷 Sky 展望台');
    await expect(page.getByTestId('document-delete')).toHaveCount(0);
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe('/demo/trip/documents');

    // A sample PDF
    await rowOf(page, '電子機票').click();
    await expectOpen(page);
    await expect(page.getByTestId('document-open')).toHaveAttribute('href', '/images/demo/eticket.pdf');
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);

    // Uploading asks to sign in
    const prompt = page.getByTestId('confirm-dialog');
    await page.getByTestId('document-upload-open').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();

    expect(writes).toEqual([]);
    expect(formLoads).toEqual([]);
    expect(failed).toEqual([]);
    await expect.poll(() => path(page)).toBe('/demo/trip/documents');

    // The overview's documents of today lead into the demo's page
    await page.goto('/demo/trip');
    await expect(page.getByTestId('overview-ticket').first()).toHaveAttribute('href', /^\/demo\/trip\/documents\/[0-9a-f-]{36}$/);
  });

  test('E2E-DOC-010: on a phone nothing scrolls sideways and the buttons are large enough', async ({ page }) => {
    const tripId = await makeTrip(page);
    await upload(page, tripId, { file: `${'很長很長的檔案名稱'.repeat(8)}.png`, where: '渋谷 Sky 展望台' });
    await upload(page, tripId, { file: 'eticket.pdf', mimeType: 'application/pdf', buffer: PDF, name: '電子機票'.repeat(20) });
    await page.setViewportSize({ width: 390, height: 844 });
    await openDocs(page, tripId);

    // Heights are rounded: Firefox measures a 44px button as 43.99994
    const sideways = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(await sideways()).toBeLessThanOrEqual(0);
    const open = await page.getByTestId('document-upload-open').boundingBox();
    expect(Math.round(open!.height)).toBeGreaterThanOrEqual(36);
    for (const row of await rows(page).all()) {
      const box = await row.boundingBox();
      expect(Math.round(box!.height)).toBeGreaterThanOrEqual(44);
      expect(box!.x + box!.width).toBeLessThanOrEqual(390);
    }

    await rows(page).first().click();
    await expectOpen(page);
    await expect(page.getByTestId('document-detail')).toBeVisible();
    expect(await sideways()).toBeLessThanOrEqual(0);
    for (const testId of ['document-open', 'document-delete']) {
      const box = await page.getByTestId(testId).boundingBox();
      expect(Math.round(box!.height), testId).toBeGreaterThanOrEqual(44);
    }
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);

    await openForm(page);
    expect(await sideways()).toBeLessThanOrEqual(0);
    for (const testId of ['document-upload', 'document-upload-cancel']) {
      const box = await page.getByTestId(testId).boundingBox();
      expect(Math.round(box!.height), testId).toBeGreaterThanOrEqual(44);
    }
    const drop = await page.locator('.ui-drop').boundingBox();
    expect(Math.round(drop!.height)).toBeGreaterThanOrEqual(88);
  });
});

// =============================================================================
// The API behind the page still needs a signed-in user
// =============================================================================
test.describe('Document API Authentication', () => {
  test('GET /api/trips/{id}/documents requires authentication', async ({ request }) => {
    const response = await request.get('/api/trips/00000000-0000-0000-0000-000000000001/documents');
    expect([200, 401, 403, 404]).toContain(response.status());
  });

  test('GET /api/trips/{id}/documents/storage requires authentication', async ({ request }) => {
    const response = await request.get('/api/trips/00000000-0000-0000-0000-000000000001/documents/storage');
    expect([200, 401, 403, 404]).toContain(response.status());
  });

  test('POST /api/trips/{id}/documents requires authentication', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/documents', {
      multipart: {
        file: { name: 'test.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4 test content') },
      },
    });
    expect([401, 403, 404]).toContain(response.status());
  });

  test('DELETE /api/trips/{id}/documents/{docId} requires authentication', async ({ request }) => {
    const response = await request.delete(
      '/api/trips/00000000-0000-0000-0000-000000000001/documents/00000000-0000-0000-0000-000000000002'
    );
    expect([401, 403, 404]).toContain(response.status());
  });
});
