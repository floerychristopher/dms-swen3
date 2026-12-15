import type { DocumentPickerAsset } from 'expo-document-picker';
import { File } from 'expo-file-system';
import { getServerUrl } from './serverUrl';

export type SummaryStatus = 'PENDING' | 'COMPLETED' | 'FAILED';

export interface DmsDocument {
  id: number;
  title: string;
  description: string | null;
  createdAt: string;
  collectionName: string | null;
  /** null for documents without a PDF */
  summaryStatus: SummaryStatus | null;
  summary: string | null;
}

const REQUEST_TIMEOUT_MS = 15_000;
const UPLOAD_TIMEOUT_MS = 60_000;

/** Error with a message that can be shown to the user. */
export class ApiError extends Error {}

async function request(path: string, init: RequestInit = {}, timeoutMs = REQUEST_TIMEOUT_MS): Promise<Response> {
  const serverUrl = await getServerUrl();
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), timeoutMs);
  let response: Response;
  try {
    response = await fetch(`${serverUrl}/api/documents${path}`, { ...init, signal: controller.signal });
  } catch {
    throw new ApiError(`Cannot reach the server at ${serverUrl}. Check the address in the settings.`);
  } finally {
    clearTimeout(timeout);
  }
  if (!response.ok) {
    throw new ApiError(await errorMessage(response));
  }
  return response;
}

/** The backend answers errors as problem details (RFC 9457). */
async function errorMessage(response: Response): Promise<string> {
  if (response.status === 413) {
    return 'The file is too large (maximum 20 MB).';
  }
  const fallback = `The server answered with an error (HTTP ${response.status}).`;
  try {
    const problem = await response.json();
    const fieldErrors = Object.values(problem.errors ?? {});
    return fieldErrors.length > 0 ? fieldErrors.join('\n') : problem.detail ?? fallback;
  } catch {
    return fallback;
  }
}

export async function listDocuments(): Promise<DmsDocument[]> {
  return (await request('')).json();
}

export async function searchDocuments(query: string): Promise<DmsDocument[]> {
  return (await request(`/search?q=${encodeURIComponent(query)}`)).json();
}

export async function getDocument(id: number): Promise<DmsDocument> {
  return (await request(`/${id}`)).json();
}

export async function deleteDocument(id: number): Promise<void> {
  await request(`/${id}`, { method: 'DELETE' });
}

export async function uploadDocument(
  title: string,
  description: string,
  pdf: DocumentPickerAsset
): Promise<DmsDocument> {
  const form = new FormData();
  // Browsers provide a file object, phones only the path of the picked file
  form.append('file', pdf.file ?? (new File(pdf.uri) as Blob));
  form.append('title', title);
  form.append('description', description);
  return (await request('', { method: 'POST', body: form }, UPLOAD_TIMEOUT_MS)).json();
}

export function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong.';
}

export function formatDate(iso: string): string {
  // Without fractions of a second, which not every JavaScript engine can parse
  return new Date(iso.slice(0, 19)).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}
