import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { ShellComponent } from './shell';
import { SessionStore } from '../../state/session.store';

describe('ShellComponent', () => {
  let component: ShellComponent;
  let fixture: ComponentFixture<ShellComponent>;
  let session: SessionStore;
  let router: Router;

  beforeEach(async () => {
    sessionStorage.clear();

    await TestBed.configureTestingModule({
      imports: [ShellComponent],
      // RouterLink needs a router to resolve against.
      providers: [provideRouter([])],
    }).compileComponents();

    session = TestBed.inject(SessionStore);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);

    fixture = TestBed.createComponent(ShellComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    sessionStorage.clear();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('warns when the backend has no configured engine', () => {
    session.setEngineConfigured(false);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('engine is not configured');
    expect(text).toContain('STOCKFISH_PATH');
  });

  it('stays quiet while the engine state is unknown', () => {
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).not.toContain('engine is not configured');
  });

  it('logs out and returns to the connect screen', () => {
    session.setToken('token');
    fixture.detectChanges();

    const button = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('button'),
    ).find((element) => element.textContent?.includes('Log out'));
    expect(button).toBeTruthy();

    button!.click();

    expect(session.token()).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/connect']);
  });
});
