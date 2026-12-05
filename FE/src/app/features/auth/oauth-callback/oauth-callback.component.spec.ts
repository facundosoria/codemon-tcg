import { ComponentFixture, TestBed } from '@angular/core/testing';
import { OAuthCallbackComponent } from './oauth-callback.component';
import { AuthService, ACCESS_TOKEN_KEY, REFRESH_TOKEN_KEY, LAUNCHER_ENTRY_KEY } from '../shared/auth.service';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of, throwError } from 'rxjs';

function makeRoute(params: Record<string, string>) {
  return { snapshot: { queryParams: params } };
}

describe('OAuthCallbackComponent', () => {
  let fixture: ComponentFixture<OAuthCallbackComponent>;
  let authSpy: jasmine.SpyObj<AuthService>;
  let router: Router;

  function setup(queryParams: Record<string, string>) {
    authSpy = jasmine.createSpyObj<AuthService>('AuthService', ['exchangeOAuthCode', 'getMe', 'setCurrentUser', 'logout']);
    authSpy.exchangeOAuthCode.and.returnValue(of({ accessToken: 'acc', refreshToken: 'ref', expiresIn: 900 }));
    authSpy.getMe.and.returnValue(of({ id: 1, username: 'ash' } as any));

    TestBed.configureTestingModule({
      imports: [OAuthCallbackComponent],
      providers: [
        provideRouter([]),
        provideTranslateService(),
        { provide: AuthService, useValue: authSpy },
        { provide: ActivatedRoute, useValue: makeRoute(queryParams) },
      ],
    });

    fixture = TestBed.createComponent(OAuthCallbackComponent);
    router = TestBed.inject(Router);
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));
  }

  afterEach(() => {
    localStorage.removeItem(ACCESS_TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    sessionStorage.removeItem(LAUNCHER_ENTRY_KEY);
  });

  it('navigates to login with error param when error is present', () => {
    setup({ error: 'access_denied' });
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(
      ['/auth/login'], { queryParams: { error: 'access_denied' } }
    );
  });

  it('navigates to login when code is missing', () => {
    setup({});
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login']);
    expect(authSpy.exchangeOAuthCode).not.toHaveBeenCalled();
  });

  it('ignores tokens sent in the URL', () => {
    setup({ token: 'acc', refreshToken: 'ref' });
    fixture.detectChanges();
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login']);
  });

  it('exchanges the code and navigates to launcher on success', () => {
    setup({ code: 'one-time' });
    fixture.detectChanges();
    expect(authSpy.exchangeOAuthCode).toHaveBeenCalledWith('one-time');
    expect(authSpy.setCurrentUser).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/launcher/play'], { replaceUrl: true });
  });

  it('still navigates to launcher when getMe errors', () => {
    setup({ code: 'one-time' });
    authSpy.getMe.and.returnValue(throwError(() => new Error('fail')));
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(['/launcher/play'], { replaceUrl: true });
  });

  it('navigates to login when the exchange fails', () => {
    setup({ code: 'used' });
    authSpy.exchangeOAuthCode.and.returnValue(throwError(() => new Error('401')));
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login'], { replaceUrl: true });
  });
});
