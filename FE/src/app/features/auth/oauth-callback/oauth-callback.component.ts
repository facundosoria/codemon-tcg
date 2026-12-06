import { ChangeDetectionStrategy, Component, OnInit, inject } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { Location } from '@angular/common';
import { catchError, of, switchMap, tap } from 'rxjs';
import { TranslatePipe } from '@ngx-translate/core';
import { AuthService, LAUNCHER_ENTRY_KEY } from '../shared/auth.service';

@Component({
  selector: 'app-oauth-callback',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe],
  template: `
    <div class="min-h-screen flex flex-col items-center justify-center bg-gray-950 gap-4">
      <div class="w-10 h-10 border-4 border-blue-500 border-t-transparent rounded-full animate-spin"></div>
      <p class="text-gray-400 text-sm">{{ 'OAUTH.SIGNING_IN' | translate }}</p>
    </div>
  `,
})
export class OAuthCallbackComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  private readonly authService = inject(AuthService);

  ngOnInit(): void {
    const params = this.route.snapshot.queryParams;
    const code = params['code'];
    const error = params['error'];

    if (error) {
      this.router.navigate(['/auth/login'], { queryParams: { error } });
      return;
    }

    if (!code) {
      this.router.navigate(['/auth/login']);
      return;
    }

    // El código es de un solo uso: se saca de la barra de direcciones y del historial.
    this.location.replaceState('/auth/callback');

    this.authService
      .exchangeOAuthCode(code)
      .pipe(
        switchMap(() =>
          this.authService.getMe().pipe(
            tap(user => this.authService.setCurrentUser(user)),
            catchError(() => of(null)),
          ),
        ),
      )
      .subscribe({
        next: () => {
          sessionStorage.setItem(LAUNCHER_ENTRY_KEY, 'true');
          void this.router.navigate(['/launcher/play'], { replaceUrl: true });
        },
        error: () => void this.router.navigate(['/auth/login'], { replaceUrl: true }),
      });
  }
}
