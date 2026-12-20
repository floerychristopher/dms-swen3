import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { setTimeout as delay } from 'node:timers/promises';
import { test } from 'node:test';

const baseUrl = process.env.DMS_BASE_URL || 'http://localhost';

test('uploads a PDF, finds its OCR content and retrieves the corresponding document', { timeout: 110_000 }, async (t) => {
  const searchTerm = 'Sunflower';
  const title = 'Integration test ' + randomUUID();
  const documents = new URL('/api/documents', baseUrl);
  const form = new FormData();
  form.append('title', title);
  form.append('file', new Blob([makePdf('Sunflower Orchard')], { type: 'application/pdf' }), 'HelloWorld.pdf');
  const upload = await fetch(documents, { method: 'POST', body: form, signal: AbortSignal.timeout(10_000) });
  assert.equal(upload.status, 201, await upload.clone().text());
  const created = await upload.json();
  assert.ok(Number.isInteger(created.id), 'Upload must return a document ID');
  const detailUrl = new URL(documents.href + '/' + created.id);
  t.after(async () => {
    const deleted = await fetch(detailUrl, { method: 'DELETE', signal: AbortSignal.timeout(10_000) });
    assert.equal(deleted.status, 204, 'The test document could not be removed');
  });
  assert.equal(created.title, title);
  assert.equal(created.summaryStatus, 'PENDING');

  const search = new URL(documents.href + '/search');
  search.searchParams.set('q', searchTerm);
  await untilSearchContains(search, created.id);

  search.searchParams.set('q', 'Unrelated' + randomUUID().replaceAll('-', ''));
  const unrelated = await getJson(search);
  assert.ok(!unrelated.some(hit => hit.id === created.id), 'An unrelated search must exclude the PDF');

  const detail = await getJson(detailUrl);
  assert.equal(detail.id, created.id);
  assert.equal(detail.title, title);
  assert.ok(!detail.title.includes(searchTerm), 'Search term must come from the PDF content');
});

async function getJson(url) {
  const response = await fetch(url, { signal: AbortSignal.timeout(8_000) });
  assert.equal(response.status, 200, await response.clone().text());
  return response.json();
}

async function untilSearchContains(url, id) {
  const deadline = Date.now() + 70_000;
  do {
    const hits = await getJson(url);
    if (hits.some(hit => hit.id === id)) {
      return;
    }
    await delay(1000);
  } while (Date.now() < deadline);
  assert.fail('OCR text was not searchable within 70 seconds. Check OCR and GenAI worker logs.');
}

function makePdf(text) {
  const stream = 'BT /F1 48 Tf 70 700 Td (' + text + ') Tj ET\n';
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources ' +
      '<< /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    '<< /Length ' + Buffer.byteLength(stream) + ' >>\nstream\n' + stream + 'endstream',
  ];
  let pdf = '%PDF-1.4\n';
  const offsets = [];
  for (const [index, object] of objects.entries()) {
    offsets.push(Buffer.byteLength(pdf));
    pdf += (index + 1) + ' 0 obj\n' + object + '\nendobj\n';
  }
  const xref = Buffer.byteLength(pdf);
  pdf += 'xref\n0 6\n0000000000 65535 f \n';
  for (const offset of offsets) {
    pdf += String(offset).padStart(10, '0') + ' 00000 n \n';
  }
  pdf += 'trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n' + xref + '\n%%EOF\n';
  return Buffer.from(pdf);
}
