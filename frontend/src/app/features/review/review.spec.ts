import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { RouterLink, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';

import { ReviewComponent } from './review';
import { ReviewStore } from '../../state/review.store';

describe('Review', () => {
  let component: ReviewComponent;
  let fixture: ComponentFixture<ReviewComponent>;
  let store: ReviewStore;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReviewComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    store = TestBed.inject(ReviewStore);
    fixture = TestBed.createComponent(ReviewComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('renders the string failure reason returned by the store', async () => {
    store.status.set('failed');
    store.errorMsg.set(
      'Chess engine is unavailable. Set STOCKFISH_PATH to your Stockfish binary and restart the backend.',
    );
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Chess engine is unavailable');
    expect(text).not.toContain('[object Object]');
  });

  it('renders a recovery screen when the analysis times out', async () => {
    store.status.set('timed_out');
    store.errorMsg.set('The analysis timed out on the server.');
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('The analysis timed out on the server.');
  });

  it('renders a recovery screen when the analysis is cancelled', async () => {
    store.status.set('cancelled');
    store.errorMsg.set('The analysis was cancelled.');
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Analysis cancelled');
    expect(text).toContain('The analysis was cancelled.');
  });

  it('wires the failure screen back button to the router', async () => {
    store.status.set('failed');
    store.errorMsg.set('boom');
    fixture.detectChanges();
    await fixture.whenStable();

    const links = fixture.debugElement.queryAll(By.directive(RouterLink));
    expect(links.length).toBeGreaterThan(0);
  });
});
