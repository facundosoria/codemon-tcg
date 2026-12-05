import {
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe, DecimalPipe, NgOptimizedImage } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { ActivatedRoute, Router } from '@angular/router';
import { ProfileService, PublicProfile, UserProfile } from '../services/profile.service';
import { LoadingSpinnerComponent } from '../../../shared/components/loading-spinner/loading-spinner.component';
import { AvatarPickerModalComponent } from '../avatar-picker-modal/avatar-picker-modal.component';
import { AuthService } from '../../auth/shared/auth.service';
import { AudioService } from '../../../shared/services/audio.service';

@Component({
  selector: 'app-profile-info',
  templateUrl: './profile-info.component.html',
  styleUrl: './profile-info.component.css',
  imports: [DatePipe, DecimalPipe, FormsModule, NgOptimizedImage, TranslatePipe, LoadingSpinnerComponent, AvatarPickerModalComponent],
})
export class ProfileInfoComponent {
  private readonly profileService = inject(ProfileService);
  private readonly destroyRef     = inject(DestroyRef);
  private readonly route          = inject(ActivatedRoute);
  private readonly router         = inject(Router);
  private readonly translate      = inject(TranslateService);
  private readonly authService    = inject(AuthService);
  private readonly audioService   = inject(AudioService);

  readonly profile       = signal<UserProfile | null>(null);
  readonly publicProfile = signal<PublicProfile | null>(null);
  readonly isPublicMode  = signal(false);
  readonly loading       = signal(true);
  readonly error         = signal<string | null>(null);

  // Avatar
  readonly avatarSaving   = signal(false);
  readonly avatarPreview  = signal<string | null>(null);
  readonly avatarModalOpen = signal(false);

  // Username edit
  readonly editingUsername = signal(false);
  readonly usernameInput   = signal('');
  readonly usernameSaving  = signal(false);
  readonly usernameError   = signal<string | null>(null);

  readonly displayAvatar = computed(() =>
    this.avatarPreview() ?? this.profile()?.avatarUrl ?? null
  );

  readonly rankProgress = computed(() => {
    const p = this.profile();
    if (!p) return 0;
    const total = p.rankingPoints + p.pointsToNextLeague;
    return total > 0 ? Math.round((p.rankingPoints / total) * 100) : 100;
  });

  readonly filterActual = signal<'todas' | 'victoria' | 'derrota' | 'empate'>('todas');

  readonly partidasFiltradas = computed(() => {
    const p = this.profile();
    if (!p) return [];
    const f = this.filterActual();
    const resultMap: Record<string, 'WIN' | 'LOSS' | 'DRAW'> = {
      victoria: 'WIN',
      derrota: 'LOSS',
      empate: 'DRAW',
    };
    return (f === 'todas' ? p.recentGames : p.recentGames.filter(g => g.result === resultMap[f]))
      .slice(0, 10);
  });

  cambiarFiltro(filtro: 'todas' | 'victoria' | 'derrota' | 'empate'): void {
    this.audioService.playSfx('/audio/button-click.m4a');
    this.filterActual.set(filtro);
  }

  readonly leagueConfig: Record<string, { image: string; next: string | null }> = {
    BRONZE:     { image: '/ranks/hex/bronze-ex-rank.png',     next: 'SILVER' },
    SILVER:     { image: '/ranks/hex/silver-ex-rank.png',     next: 'GOLD' },
    GOLD:       { image: '/ranks/hex/gold-ex-rank.png',       next: 'DIAMOND' },
    DIAMOND:    { image: '/ranks/hex/diamond-ex-rank.png',    next: 'CRIMSON' },
    CRIMSON:    { image: '/ranks/hex/crimson-ex-rank.png',    next: 'IRIDESCENT' },
    IRIDESCENT: { image: '/ranks/hex/iridescent-ex-rank.png', next: null },
  };

  constructor() {
    this.route.queryParamMap
      .pipe(takeUntilDestroyed())
      .subscribe(params => {
        const username = params.get('user');
        this.loading.set(true);
        this.error.set(null);

        if (username) {
          this.isPublicMode.set(true);
          this.profileService.getPublicProfile(username)
            .pipe(takeUntilDestroyed(this.destroyRef))
            .subscribe({
              next: (data) => { this.publicProfile.set(data); this.loading.set(false); },
              error: () => { this.error.set(this.translate.instant('PROFILE.INFO.ERROR.LOAD')); this.loading.set(false); },
            });
        } else {
          this.isPublicMode.set(false);
          this.profileService.getMyProfile()
            .pipe(takeUntilDestroyed(this.destroyRef))
            .subscribe({
              next: (data) => { this.profile.set(data); this.usernameInput.set(data.username); this.loading.set(false); },
              error: () => { this.error.set(this.translate.instant('PROFILE.INFO.ERROR.LOAD')); this.loading.set(false); },
            });
        }
      });
  }

  goBackToMyProfile(): void {
    this.router.navigate(['/launcher/profile/info']);
  }

  // ── Avatar ───────────────────────────────────────────────────────────────

  openAvatarPicker(): void {
    this.audioService.playSfx('/audio/button-click.m4a');
    this.avatarModalOpen.set(true);
  }

  closeAvatarPicker(): void {
    if (this.avatarSaving()) return;
    this.audioService.playSfx('/audio/button-click.m4a');
    this.avatarModalOpen.set(false);
  }

  onAvatarChosen(avatarUrl: string): void {
    if (avatarUrl === this.profile()?.avatarUrl) {
      this.avatarModalOpen.set(false);
      return;
    }
    this.saveAvatar(avatarUrl);
  }

  private saveAvatar(avatarUrl: string): void {
    this.avatarSaving.set(true);
    this.avatarPreview.set(avatarUrl);
    this.profileService.updateAvatar(avatarUrl)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.avatarSaving.set(false);
          this.avatarModalOpen.set(false);
          const p = this.profile();
          if (p) this.profile.set({ ...p, avatarUrl });
          // Reflect the new avatar in the topbar / shared user state.
          this.authService.patchCurrentUser({ avatarUrl });
        },
        error: () => {
          this.avatarSaving.set(false);
          this.avatarPreview.set(null);
        },
      });
  }

  // ── Username ──────────────────────────────────────────────────────────────

  startEditUsername(): void {
    this.audioService.playSfx('/audio/button-click.m4a');
    this.usernameError.set(null);
    this.editingUsername.set(true);
  }

  cancelEditUsername(): void {
    this.audioService.playSfx('/audio/cancel_btn_sfx.mp3');
    this.usernameInput.set(this.profile()?.username ?? '');
    this.usernameError.set(null);
    this.editingUsername.set(false);
  }

  saveUsername(): void {
    this.audioService.playSfx('/audio/button-click.m4a');
    const value = this.usernameInput().trim();
    if (!value || value === this.profile()?.username) {
      this.editingUsername.set(false);
      return;
    }
    this.usernameSaving.set(true);
    this.usernameError.set(null);
    this.profileService.updateUsername(value)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          const p = this.profile();
          if (p) this.profile.set({ ...p, username: value });
          // Reflect the new name in the topbar / home greeting.
          this.authService.patchCurrentUser({ username: value });
          this.usernameSaving.set(false);
          this.editingUsername.set(false);
        },
        error: (err) => {
          this.usernameSaving.set(false);
          this.usernameError.set(
            this.translate.instant(err.status === 409 ? 'PROFILE.INFO.ERROR.TAKEN' : 'PROFILE.INFO.ERROR.SAVE')
          );
        },
      });
  }

  // ── Helpers ───────────────────────────────────────────────────────────────

  // Misma definición que la API y la tabla de posiciones: los empates no cuentan.
  winRatePct(p: UserProfile | PublicProfile): string {
    const total = p.wins + p.losses;
    if (total === 0) return '0%';
    return ((p.wins / total) * 100).toFixed(0) + '%';
  }

  winRateState(p: UserProfile | PublicProfile): 'good' | 'mid' | 'bad' {
    const total = p.wins + p.losses;
    if (total === 0) return 'bad';
    const pct = (p.wins / total) * 100;
    return pct >= 50 ? 'good' : pct >= 30 ? 'mid' : 'bad';
  }

  formatUsername(name: string): string {
  return name.replace(/_/g, ' ').toLowerCase()
    .replace(/\b\w/g, c => c.toUpperCase());
  }
}
