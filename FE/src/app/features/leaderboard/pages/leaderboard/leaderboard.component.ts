import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { toSignal } from '@angular/core/rxjs-interop';
import { Subject, startWith, switchMap } from 'rxjs';

import { RouterLink } from '@angular/router';
import { NgIconComponent } from '@ng-icons/core';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { AuthService } from '../../../../features/auth/shared/auth.service';
import { LeaderboardService } from '../../../../shared/services/leaderboard.service';
import { AudioService } from '../../../../shared/services/audio.service';
import { LoadingSpinnerComponent } from '../../../../shared/components/loading-spinner/loading-spinner.component';
import { LeaderboardEntry, LeaderboardPage } from '../../../../shared/models/leaderboard.models';

const PAGE_SIZE = 10;

interface LeagueConfig {
  image: string;
  color: string;
}

const LEAGUE_CONFIG: Record<string, LeagueConfig> = {
  BRONZE:     { image: '/ranks/hex/bronze-ex-rank.png',     color: '#b87333' },
  SILVER:     { image: '/ranks/hex/silver-ex-rank.png',     color: '#c0c0c0' },
  GOLD:       { image: '/ranks/hex/gold-ex-rank.png',       color: '#c9a227' },
  DIAMOND:    { image: '/ranks/hex/diamond-ex-rank.png',    color: '#5b9bd5' },
  CRIMSON:    { image: '/ranks/hex/crimson-ex-rank.png',    color: '#dc2626' },
  IRIDESCENT: { image: '/ranks/hex/iridescent-ex-rank.png', color: '#a855f7' },
};

@Component({
  selector: 'app-leaderboard',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LoadingSpinnerComponent, RouterLink, NgIconComponent, TranslatePipe],
  template: `
    <div class="flex flex-col min-h-screen bg-[var(--bg-primary)]">

      <!-- Tab navigation (mirrors profile tabs, inverted) -->
      <nav style="display:flex;padding:0 24px;border-bottom:1px solid rgba(255,255,255,0.06);flex-shrink:0;">
        <a routerLink="/launcher/profile"
           style="position:relative;display:flex;align-items:center;gap:6px;height:44px;padding:0 24px;font-family:var(--font-family-base);font-size:11px;font-weight:400;letter-spacing:1.5px;text-transform:uppercase;color:#64748b;text-decoration:none;transition:color 0.2s;border-bottom:2px solid transparent;margin-bottom:-1px;">
          <ng-icon name="heroUserCircle" size="13" />
          {{ 'PROFILE.TAB_INFO' | translate }}
        </a>
        <span style="position:relative;display:flex;align-items:center;height:44px;padding:0 24px;font-family:var(--font-family-base);font-size:11px;font-weight:400;letter-spacing:1.5px;text-transform:uppercase;color:var(--gold);border-bottom:2px solid var(--gold);margin-bottom:-1px;margin-left:auto;">
          {{ 'LEADERBOARD.TITLE' | translate }}
        </span>
      </nav>

      <div class="p-4 sm:p-6">

      <!-- Header -->
      <div class="max-w-3xl mx-auto mb-5 flex items-end justify-between gap-4">
        <div>
          <h1 class="text-2xl font-bold text-[var(--text-primary)] mb-1">{{ 'LEADERBOARD.TITLE' | translate }}</h1>
          <p class="text-sm text-[var(--text-secondary)]">{{ 'LEADERBOARD.SUBTITLE' | translate }}</p>
        </div>
        @if (!loading() && !error()) {
          <span class="text-[11px] uppercase tracking-[1.5px] text-[var(--text-dim)] whitespace-nowrap pb-1">
            {{ (totalElements() === 1 ? 'LEADERBOARD.TRAINERS_COUNT_ONE' : 'LEADERBOARD.TRAINERS_COUNT') | translate: { count: totalElements() } }}
          </span>
        }
      </div>

      <!-- Filter pills -->
      <div class="max-w-3xl mx-auto mb-4 flex gap-2">
        <button
          class="px-4 py-1.5 rounded-full text-xs font-semibold tracking-wide transition-colors"
          [style.background]="activeFilter() === 'pvp' ? 'var(--gold)' : 'transparent'"
          [style.color]="activeFilter() === 'pvp' ? '#2a2208' : 'var(--text-secondary)'"
          [style.border]="activeFilter() === 'pvp' ? 'none' : '1px solid var(--border)'"
          (click)="setFilter('pvp')">
          {{ 'LEADERBOARD.FILTER_RANKED' | translate }}
        </button>
        <button
          class="px-4 py-1.5 rounded-full text-xs font-semibold tracking-wide transition-colors"
          [style.background]="activeFilter() === 'all' ? 'var(--gold)' : 'transparent'"
          [style.color]="activeFilter() === 'all' ? '#2a2208' : 'var(--text-secondary)'"
          [style.border]="activeFilter() === 'all' ? 'none' : '1px solid var(--border)'"
          (click)="setFilter('all')">
          {{ 'LEADERBOARD.FILTER_ALL' | translate }}
        </button>
      </div>

      <!-- List -->
      <div class="max-w-3xl mx-auto">

        @if (loading()) {
          <div class="flex justify-center py-16">
            <app-loading-spinner [message]="'LEADERBOARD.LOADING' | translate" />
          </div>
        } @else if (error()) {
          <div class="text-center py-16 text-[var(--text-secondary)]">
            <p class="text-lg">{{ 'LEADERBOARD.LOAD_ERROR' | translate }}</p>
            <button
              class="mt-4 px-4 py-2 rounded-lg text-sm"
              style="background:var(--gold);color:#2a2208;font-weight:600;"
              (click)="reload()">
              {{ 'LEADERBOARD.RETRY' | translate }}
            </button>
          </div>
        } @else {

          <!-- "Your position" hero (All Modes only) -->
          @if (activeFilter() === 'all' && myRankEntry(); as me) {
            <div class="rounded-xl mb-3 px-5 py-3"
                 style="border:1px solid var(--gold);background:linear-gradient(90deg,rgba(201,162,39,0.16),rgba(201,162,39,0.03));">
              <div class="lb-grid">
                <!-- Rank -->
                <div class="flex flex-col items-center text-center">
                  <span class="text-[8px] uppercase tracking-[1px] leading-none" style="color:var(--gold);">{{ 'LEADERBOARD.YOUR_POS' | translate }}</span>
                  <span class="font-bold text-xl leading-tight" style="color:var(--gold-light);">#{{ me.rank }}</span>
                </div>

                <!-- League emblem -->
                <div class="flex items-center justify-center" style="height:50px;">
                  @if (leagueEmblem(me.league); as emblem) {
                    <img [src]="emblem" [alt]="leagueLabel(me.league)"
                         width="46" height="50" style="width:46px;height:50px;object-fit:contain;" />
                  }
                </div>

                <!-- Name -->
                <div class="min-w-0">
                  <div class="flex items-center gap-2 flex-wrap">
                    <span class="font-bold text-base truncate" style="color:var(--gold-light);">{{ me.username }}</span>
                    @if (me.league) {
                      <span class="text-[10px] font-semibold uppercase tracking-[1px]"
                            [style.color]="leagueColor(me.league)">{{ leagueLabel(me.league) }}</span>
                    }
                  </div>
                  @if (hasGames(me)) {
                    <div class="sm:hidden text-[11px] text-[var(--text-secondary)] mt-0.5">
                      {{ me.wins }}W · {{ me.losses }}L · {{ me.draws }}D
                      · <span [style.color]="winRateColor(me)">{{ winRatePct(me) }}%</span>
                    </div>
                  } @else {
                    <div class="sm:hidden text-[11px] text-[var(--text-dim)] italic mt-0.5">{{ 'LEADERBOARD.NO_MATCHES' | translate }}</div>
                  }
                </div>

                <!-- Record (center column, desktop) -->
                <div class="hidden sm:block text-center">
                  @if (hasGames(me)) {
                    <span class="text-[11px] text-[var(--text-secondary)]">
                      {{ me.wins }}W · {{ me.losses }}L · {{ me.draws }}D
                      · <span [style.color]="winRateColor(me)">{{ winRatePct(me) }}%</span>
                    </span>
                  } @else {
                    <span class="text-[11px] text-[var(--text-dim)] italic">{{ 'LEADERBOARD.NO_MATCHES' | translate }}</span>
                  }
                </div>

                <!-- Rating -->
                <div class="text-right">
                  <div class="text-[9px] uppercase tracking-[1px] text-[var(--text-secondary)]">{{ 'LEADERBOARD.RATING' | translate }}</div>
                  <div class="font-bold text-xl leading-tight" style="color:var(--gold-light);">{{ me.skillRating }}</div>
                </div>
              </div>

              @if (pageOf(me.rank) !== currentPage()) {
                <div class="flex justify-end mt-2">
                  <button
                    class="px-2.5 py-1 rounded-full text-[10px] font-semibold whitespace-nowrap transition-colors"
                    style="background:var(--gold);color:#2a2208;"
                    (click)="goToPage(pageOf(me.rank))">
                    {{ 'LEADERBOARD.GOTO_MY_POS' | translate }}
                  </button>
                </div>
              }
            </div>
          }

          <!-- Column legend -->
          @if (entries().length > 0) {
            <div class="lb-grid px-5 mb-1.5 text-[11px] uppercase tracking-[1.5px] text-[var(--text-secondary)]">
              <span class="text-center">#</span>
              <span class="text-center">{{ 'LEADERBOARD.COL_LEAGUE' | translate }}</span>
              <span class="min-w-0">{{ 'LEADERBOARD.COL_TRAINER' | translate }}</span>
              <span class="hidden sm:block text-center">{{ 'LEADERBOARD.COL_MATCHES' | translate }}</span>
              <span class="text-right">{{ 'LEADERBOARD.RATING' | translate }}</span>
            </div>
          }

          <div class="rounded-xl border p-2 flex flex-col gap-1.5"
               style="border-color:var(--border);background:#080810;">
            @for (entry of entries(); track entry.userId) {
              <div class="lb-grid rounded-lg px-3 py-2.5 transition-colors"
                   [style.background]="rowBackground(entry)"
                   [style.border]="isCurrentUser(entry) ? '1px solid var(--gold)' : '1px solid transparent'">

                <!-- Rank / trophy -->
                <span class="text-center font-bold text-sm"
                      [style.color]="entry.rank === 1 ? 'var(--gold-light)' : (isCurrentUser(entry) ? 'var(--gold)' : 'var(--text-secondary)')">
                  @if (entry.rank === 1) {
                    <ng-icon name="heroTrophy" size="16" />
                  } @else {
                    {{ entry.rank }}
                  }
                </span>

                <!-- League emblem -->
                <div class="flex items-center justify-center" style="height:42px;">
                  @if (leagueEmblem(entry.league); as emblem) {
                    <img [src]="emblem" [alt]="leagueLabel(entry.league)"
                         width="38" height="42" loading="lazy"
                         style="width:38px;height:42px;object-fit:contain;" />
                  } @else {
                    <span class="text-[var(--text-dim)]">—</span>
                  }
                </div>

                <!-- Name (+ record inline on mobile) -->
                <div class="min-w-0">
                  <div class="flex items-center gap-2 flex-wrap">
                    <span class="font-semibold text-sm truncate"
                          [style.color]="isCurrentUser(entry) || entry.rank === 1 ? 'var(--gold-light)' : 'var(--text-primary)'">
                      {{ entry.username }}
                    </span>
                    @if (entry.league) {
                      <span class="text-[10px] font-semibold uppercase tracking-[1px]"
                            [style.color]="leagueColor(entry.league)">
                        {{ leagueLabel(entry.league) }}
                      </span>
                    }
                    @if (isCurrentUser(entry)) {
                      <span class="text-[10px] text-[var(--gold)] font-normal">{{ 'LEADERBOARD.YOU' | translate }}</span>
                    }
                  </div>
                  @if (hasGames(entry)) {
                    <div class="sm:hidden text-[11px] text-[var(--text-secondary)] mt-0.5">
                      {{ entry.wins }}W · {{ entry.losses }}L · {{ entry.draws }}D
                      · <span [style.color]="winRateColor(entry)">{{ winRatePct(entry) }}%</span>
                    </div>
                  } @else {
                    <div class="sm:hidden text-[11px] text-[var(--text-dim)] italic mt-0.5">{{ 'LEADERBOARD.NO_MATCHES' | translate }}</div>
                  }
                </div>

                <!-- Record (center column, desktop) -->
                <div class="hidden sm:block text-center">
                  @if (hasGames(entry)) {
                    <span class="text-[11px] text-[var(--text-secondary)]">
                      {{ entry.wins }}W · {{ entry.losses }}L · {{ entry.draws }}D
                      · <span [style.color]="winRateColor(entry)">{{ winRatePct(entry) }}%</span>
                    </span>
                  } @else {
                    <span class="text-[11px] text-[var(--text-dim)] italic">{{ 'LEADERBOARD.NO_MATCHES' | translate }}</span>
                  }
                </div>

                <!-- Rating -->
                <div class="text-right font-bold text-lg"
                     style="color:var(--gold-light);">
                  {{ entry.skillRating }}
                </div>
              </div>
            } @empty {
              <div class="px-4 py-12 text-center text-[var(--text-secondary)]">
                {{ 'LEADERBOARD.EMPTY' | translate }}
              </div>
            }
          </div>

          <!-- Pagination -->
          @if (totalPages() > 1) {
            <div class="flex items-center justify-center gap-1.5 mt-4 flex-wrap">
              <button
                class="w-8 h-8 rounded-lg text-sm transition-opacity flex items-center justify-center"
                style="background:var(--bg-card);color:var(--text-secondary);border:1px solid var(--border);"
                [class.opacity-40]="currentPage() === 0"
                [disabled]="currentPage() === 0"
                [attr.aria-label]="'LEADERBOARD.PREV_PAGE' | translate"
                (click)="prevPage()">
                ←
              </button>

              @for (p of pageNumbers(); track $index) {
                @if (p === '…') {
                  <span class="w-8 h-8 flex items-center justify-center text-xs text-[var(--text-dim)]">…</span>
                } @else {
                  <button
                    class="min-w-8 h-8 px-2 rounded-lg text-sm font-semibold transition-colors flex items-center justify-center"
                    [style.background]="p === currentPage() ? 'var(--gold)' : 'var(--bg-card)'"
                    [style.color]="p === currentPage() ? '#2a2208' : 'var(--text-secondary)'"
                    [style.border]="p === currentPage() ? 'none' : '1px solid var(--border)'"
                    (click)="goToPage($any(p))">
                    {{ $any(p) + 1 }}
                  </button>
                }
              }

              <button
                class="w-8 h-8 rounded-lg text-sm transition-opacity flex items-center justify-center"
                style="background:var(--bg-card);color:var(--text-secondary);border:1px solid var(--border);"
                [class.opacity-40]="currentPage() >= totalPages() - 1"
                [disabled]="currentPage() >= totalPages() - 1"
                [attr.aria-label]="'LEADERBOARD.NEXT_PAGE' | translate"
                (click)="nextPage()">
                →
              </button>
            </div>
          }
        }

      </div>

      </div>
    </div>
  `,
  styles: [`
    .lb-grid {
      display: grid;
      grid-template-columns: 28px 40px minmax(0, 1fr) 64px;
      gap: 12px;
      align-items: center;
    }
    @media (min-width: 640px) {
      .lb-grid {
        grid-template-columns: 32px 44px minmax(0, 1.3fr) minmax(0, 1fr) 64px;
        gap: 16px;
      }
    }
  `],
})
export class LeaderboardComponent implements OnInit {
  private readonly leaderboardService = inject(LeaderboardService);
  private readonly authService = inject(AuthService);
  private readonly audioService = inject(AudioService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly translate = inject(TranslateService);

  readonly currentUser = toSignal(this.authService.currentUser$, { initialValue: null });

  readonly activeFilter = signal<'pvp' | 'all'>('pvp');
  readonly currentPage = signal(0);
  readonly loading = signal(true);
  readonly error = signal(false);

  private readonly leaderboardData = signal<LeaderboardPage | null>(null);
  readonly myRankEntry = signal<LeaderboardEntry | null>(null);
  private readonly trigger$ = new Subject<void>();

  readonly entries = computed(() => this.leaderboardData()?.content ?? []);
  readonly totalPages = computed(() => this.leaderboardData()?.totalPages ?? 0);
  readonly totalElements = computed(() => this.leaderboardData()?.totalElements ?? 0);

  readonly pageNumbers = computed<(number | string)[]>(() => {
    const total = this.totalPages();
    const cur = this.currentPage();
    if (total <= 7) return Array.from({ length: total }, (_, i) => i);

    const pages: (number | string)[] = [0];
    const start = Math.max(1, cur - 1);
    const end = Math.min(total - 2, cur + 1);
    if (start > 1) pages.push('…');
    for (let i = start; i <= end; i++) pages.push(i);
    if (end < total - 2) pages.push('…');
    pages.push(total - 1);
    return pages;
  });

  ngOnInit(): void {
    this.trigger$.pipe(
      startWith(null),
      switchMap(() => {
        this.loading.set(true);
        this.error.set(false);
        return this.leaderboardService.getLeaderboard(this.activeFilter(), this.currentPage(), PAGE_SIZE);
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe({
      next: (data) => {
        this.leaderboardData.set(data);
        this.loading.set(false);
      },
      error: () => {
        this.error.set(true);
        this.loading.set(false);
      },
    });

    this.loadMyEntry();
  }

  private loadMyEntry(): void {
    if (!this.currentUser()) {
      this.myRankEntry.set(null);
      return;
    }
    this.leaderboardService.getMyEntry(this.activeFilter())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (entry) => this.myRankEntry.set(entry),
        error: () => this.myRankEntry.set(null),
      });
  }

  setFilter(filter: 'pvp' | 'all'): void {
    if (this.activeFilter() === filter) return;
    this.audioService.playSfx('/audio/button-click.m4a');
    this.activeFilter.set(filter);
    this.currentPage.set(0);
    this.trigger$.next();
    this.loadMyEntry();
  }

  pageOf(rank: number): number {
    return Math.floor((rank - 1) / PAGE_SIZE);
  }

  goToPage(page: number): void {
    if (page < 0 || page > this.totalPages() - 1 || page === this.currentPage()) return;
    this.audioService.playSfx('/audio/button-click.m4a');
    this.currentPage.set(page);
    this.trigger$.next();
  }

  prevPage(): void {
    if (this.currentPage() === 0) return;
    this.audioService.playSfx('/audio/button-click.m4a');
    this.currentPage.update(p => p - 1);
    this.trigger$.next();
  }

  nextPage(): void {
    if (this.currentPage() >= this.totalPages() - 1) return;
    this.audioService.playSfx('/audio/button-click.m4a');
    this.currentPage.update(p => p + 1);
    this.trigger$.next();
  }

  reload(): void {
    this.audioService.playSfx('/audio/button-click.m4a');
    this.trigger$.next();
  }

  isCurrentUser(entry: LeaderboardEntry): boolean {
    return this.currentUser()?.id === entry.userId;
  }

  hasGames(entry: LeaderboardEntry): boolean {
    return (entry.wins + entry.losses + entry.draws) > 0;
  }

  leagueEmblem(league?: string): string | null {
    return LEAGUE_CONFIG[league?.toUpperCase() ?? '']?.image ?? null;
  }

  leagueLabel(league?: string): string {
    const key = league?.toUpperCase() ?? '';
    if (!LEAGUE_CONFIG[key]) return league ?? '—';
    return this.translate.instant('PROFILE.INFO.LEAGUE.' + key);
  }

  leagueColor(league?: string): string {
    return LEAGUE_CONFIG[league?.toUpperCase() ?? '']?.color ?? 'var(--text-secondary)';
  }

  /** La API entrega winRate como fracción (0–1); en pantalla se muestra como porcentaje entero. */
  winRatePct(entry: LeaderboardEntry): number {
    return Math.round(entry.winRate * 100);
  }

  winRateColor(entry: LeaderboardEntry): string {
    return this.winRatePct(entry) >= 60 ? '#97c459' : 'var(--text-secondary)';
  }

  rowBackground(entry: LeaderboardEntry): string {
    if (this.isCurrentUser(entry)) return 'rgba(201,162,39,0.1)';
    if (entry.rank === 1) return 'linear-gradient(90deg,rgba(201,162,39,0.14),transparent)';
    return 'var(--bg-card)';
  }
}
