import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { authInterceptor } from './auth/auth.interceptor';
import { AuthService } from './auth/auth.service';
import { ROSTER_API_URL } from './roster/roster-gateway';
import { RosterPage } from './roster/roster-page';

describe('App', () => {
  beforeEach(async () => {
    localStorage.clear();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('should create the app and redirect unauthenticated users to /login', async () => {
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/');
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    expect(router.url).toBe('/login');
  });

  it('should expose hasPermission and show read-only mode for STANDARD_USER', async () => {
    localStorage.setItem(
      'workspace_roster_auth',
      JSON.stringify({
        token: 'jwt-token-123',
        roles: ['STANDARD_USER'],
        permissions: ['VIEW_USERS'],
        user: {
          id: 2,
          displayName: 'Standard User',
          workEmail: 'user@local.dev',
          roles: [{ id: 2, name: 'STANDARD_USER', systemProtected: false }],
          permissions: ['VIEW_USERS'],
        },
      }),
    );

    const auth = TestBed.inject(AuthService);
    expect(auth.isAuthenticated()).toBe(true);
    expect(auth.hasPermission('VIEW_USERS')).toBe(true);
    expect(auth.hasPermission('MANAGE_USERS')).toBe(false);
    expect(auth.hasPermission('MANAGE_ROLES')).toBe(false);

    const fixture = TestBed.createComponent(RosterPage);
    const http = TestBed.inject(HttpTestingController);
    const req = http.expectOne(ROSTER_API_URL);
    expect(req.request.headers.get('Authorization')).toBe('Bearer jwt-token-123');
    req.flush([
      {
        id: 1,
        displayName: 'System Admin',
        workEmail: 'admin@local.dev',
        roles: [{ id: 1, name: 'ADMIN', systemProtected: true }],
        permissions: ['VIEW_USERS', 'MANAGE_USERS', 'MANAGE_ROLES', 'MANAGE_PRODUCTS'],
      },
    ]);

    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.textContent).toContain('Read-only directory');
    expect(compiled.textContent).toContain('ADMIN');
    expect(compiled.querySelector('app-roster-form')).toBeNull();
    http.verify();
  });
});
