import { Component, DestroyRef, inject, OnInit, ChangeDetectorRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatListModule } from '@angular/material/list';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { catchError, debounceTime, distinctUntilChanged, map, of, switchMap } from 'rxjs';
import { DocumentService } from '../../services/document.service';
import { CollectionService } from '../../services/collection.service';
import { DocumentResponse } from '../../models/document.model';
import { CollectionResponse } from '../../models/collection.model';

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [
    CommonModule, RouterLink, ReactiveFormsModule, MatCardModule, MatButtonModule,
    MatListModule, MatIconModule, MatFormFieldModule, MatInputModule
  ],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss'
})
export class Dashboard implements OnInit {
  documents: DocumentResponse[] = [];
  collections: CollectionResponse[] = [];
  readonly searchTerm = new FormControl('', { nonNullable: true });
  searchActive = false;
  searchError: string | null = null;

  private documentService = inject(DocumentService);
  private collectionService = inject(CollectionService);
  private cdr = inject(ChangeDetectorRef);
  private destroyRef = inject(DestroyRef);

  ngOnInit(): void {
    this.loadData();
    this.searchWhileTyping();
  }

  /** Searches shortly after the last key press; an empty field shows all documents again. */
  private searchWhileTyping(): void {
    this.searchTerm.valueChanges.pipe(
      map(term => term.trim()),
      debounceTime(300),
      distinctUntilChanged(),
      switchMap(term => (term ? this.documentService.search(term) : this.documentService.getAll()).pipe(
        map(documents => ({ term, documents, error: null as string | null })),
        catchError(err => of({
          term, documents: [] as DocumentResponse[], error: err.error?.detail ?? 'Search failed.'
        }))
      )),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(result => {
      this.searchActive = result.term.length > 0;
      this.documents = result.documents;
      this.searchError = result.error;
      this.cdr.detectChanges();
    });
  }

  loadData(): void {
    this.documentService.getAll().subscribe(docs => {
      this.documents = docs;
      this.cdr.detectChanges();
    });
    this.collectionService.getAll().subscribe(cols => {
      this.collections = cols;
      this.cdr.detectChanges();
    });
  }
}
