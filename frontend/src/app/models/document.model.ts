export type SummaryStatus = 'PENDING' | 'COMPLETED' | 'FAILED';

export interface DocumentResponse {
  id: number;
  title: string;
  description?: string;
  createdAt: string;
  updatedAt?: string;
  collectionId?: number;
  collectionName?: string;
  /** Not set for documents without a PDF. */
  summaryStatus?: SummaryStatus | null;
  summary?: string | null;
}

export interface DocumentRequest {
  title: string;
  description?: string;
  collectionId?: number;
}
