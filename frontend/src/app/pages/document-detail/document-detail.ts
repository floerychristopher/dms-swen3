import { Component, DestroyRef, OnInit, inject, ChangeDetectorRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router, RouterModule } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { EMPTY, catchError, exhaustMap, takeWhile, timer } from 'rxjs';
import { DocumentService } from '../../services/document.service';
import { DocumentResponse } from '../../models/document.model';

/** How often a pending summary is checked again. */
const SUMMARY_POLL_INTERVAL_MS = 3000;

@Component({
  selector: 'app-document-detail',
  imports: [CommonModule, RouterModule, MatCardModule, MatButtonModule, MatIconModule, MatProgressBarModule],
  styleUrl: './document-detail.scss',
  templateUrl: './document-detail.html',
})
export class DocumentDetail implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly documentService = inject(DocumentService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly destroyRef = inject(DestroyRef);

  document: DocumentResponse | null = null;
  error: string | null = null;

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      this.loadDocument(+id);
    }
  }

  loadDocument(id: number): void {
    this.documentService.getById(id).subscribe({
      next: (doc) => {
        this.document = doc;
        this.cdr.detectChanges();
        if (doc.summaryStatus === 'PENDING') {
          this.waitForSummary(id);
        }
      },
      error: (err) => {
        console.error('Failed to load document', err);
        this.error = 'Failed to load document.';
      }
    });
  }

  /** Reloads the document until the workers finished; stops when the user leaves the page. */
  private waitForSummary(id: number): void {
    timer(SUMMARY_POLL_INTERVAL_MS, SUMMARY_POLL_INTERVAL_MS).pipe(
      // A single failed request must not stop the polling
      exhaustMap(() => this.documentService.getById(id).pipe(catchError(() => EMPTY))),
      takeWhile(doc => doc.summaryStatus === 'PENDING', true),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(doc => {
      this.document = doc;
      this.cdr.detectChanges();
    });
  }

  deleteDocument(): void {
    if (this.document && confirm('Are you sure you want to delete this document?')) {
      this.documentService.delete(this.document.id).subscribe({
        next: () => {
          this.router.navigate(['/']);
        },
        error: (err) => {
          console.error('Failed to delete document', err);
          this.error = 'Failed to delete document.';
          this.cdr.detectChanges();
        }
      });
    }
  }
}
