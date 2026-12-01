import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ShellComponent } from './shell';
import { provideRouter } from '@angular/router'; // <-- L'import magique

describe('ShellComponent', () => {
  let component: ShellComponent;
  let fixture: ComponentFixture<ShellComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ShellComponent],
      // On ajoute ceci pour que les "routerLink" fonctionnent dans le test
      providers: [provideRouter([])] 
    })
    .compileComponents();

    fixture = TestBed.createComponent(ShellComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});