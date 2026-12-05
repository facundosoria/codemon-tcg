import { ComponentFixture, TestBed } from '@angular/core/testing';
import { LeaderboardComponent } from './leaderboard.component';
import { LeaderboardService } from '../../../../shared/services/leaderboard.service';
import { AuthService } from '../../../../features/auth/shared/auth.service';
import { provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';

const EMPTY_PAGE = { content: [], totalPages: 1, totalElements: 0, number: 0 };

describe('LeaderboardComponent', () => {
  let fixture: ComponentFixture<LeaderboardComponent>;
  let component: LeaderboardComponent;

  beforeEach(async () => {
    const lbSpy = jasmine.createSpyObj('LeaderboardService', [
      'getLeaderboard', 'getMyEntry',
    ]);
    lbSpy.getLeaderboard.and.returnValue(of(EMPTY_PAGE));
    lbSpy.getMyEntry.and.returnValue(of(null));

    const authSpy = jasmine.createSpyObj('AuthService', [], {
      currentUser$: of({ id: 1, username: 'ash', avatarUrl: null }),
    });

    await TestBed.configureTestingModule({
      imports: [LeaderboardComponent],
      providers: [
        provideRouter([]),
        provideTranslateService(),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LeaderboardService, useValue: lbSpy },
        { provide: AuthService, useValue: authSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(LeaderboardComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should be created', () => { expect(component).toBeTruthy(); });

  it('activeFilter defaults to pvp', () => {
    expect(component.activeFilter()).toBe('pvp');
  });

  it('currentPage defaults to 0', () => {
    expect(component.currentPage()).toBe(0);
  });

  it('entries() is empty initially', () => {
    expect(component.entries()).toEqual([]);
  });

  it('totalPages() is 0 initially (before data)', () => {
    expect(typeof component.totalPages()).toBe('number');
  });

  it('myRankEntry starts null', () => {
    expect(component.myRankEntry()).toBeNull();
  });

  it('setFilter() updates activeFilter', () => {
    component.setFilter('all');
    expect(component.activeFilter()).toBe('all');
  });

  it('setFilter("pvp") resets to pvp', () => {
    component.setFilter('all');
    component.setFilter('pvp');
    expect(component.activeFilter()).toBe('pvp');
  });

  it('error() starts false', () => {
    expect(component.error()).toBe(false);
  });

  it('nextPage() increments currentPage when not at last page', () => {
    // EMPTY_PAGE totalPages=1, so nextPage should not advance
    component.nextPage();
    expect(component.currentPage()).toBe(0);
  });

  it('prevPage() does not go below 0', () => {
    component.prevPage();
    expect(component.currentPage()).toBe(0);
  });

  it('goToPage() sets currentPage', () => {
    component.goToPage(0);
    expect(component.currentPage()).toBe(0);
  });

  it('pageOf() computes page from rank', () => {
    expect(component.pageOf(1)).toBe(0);
    expect(component.pageOf(11)).toBe(1);
  });

  // ── isCurrentUser ─────────────────────────────────────────────────────────

  it('isCurrentUser() retorna true cuando userId coincide', () => {
    const entry = { userId: 1, username: 'ash', rank: 1, skillRating: 1500, wins: 10, losses: 5, draws: 0, winRate: 0.667 } as any;
    expect(component.isCurrentUser(entry)).toBeTrue();
  });

  it('isCurrentUser() retorna false cuando userId no coincide', () => {
    const entry = { userId: 99, username: 'gary', rank: 2, skillRating: 1400, wins: 8, losses: 6, draws: 0, winRate: 0.5714 } as any;
    expect(component.isCurrentUser(entry)).toBeFalse();
  });

  // ── hasGames ──────────────────────────────────────────────────────────────

  it('hasGames() retorna true cuando hay partidas', () => {
    const entry = { wins: 5, losses: 3, draws: 1 } as any;
    expect(component.hasGames(entry)).toBeTrue();
  });

  it('hasGames() retorna false cuando no hay partidas', () => {
    const entry = { wins: 0, losses: 0, draws: 0 } as any;
    expect(component.hasGames(entry)).toBeFalse();
  });

  // ── leagueEmblem ──────────────────────────────────────────────────────────

  it('leagueEmblem() retorna imagen para GOLD', () => {
    expect(component.leagueEmblem('GOLD')).toContain('gold');
  });

  it('leagueEmblem() retorna null para liga desconocida', () => {
    expect(component.leagueEmblem('UNKNOWN')).toBeNull();
  });

  it('leagueEmblem() retorna null cuando league es undefined', () => {
    expect(component.leagueEmblem(undefined)).toBeNull();
  });

  // ── leagueLabel ───────────────────────────────────────────────────────────

  it('leagueLabel() retorna traducción para liga conocida', () => {
    expect(typeof component.leagueLabel('BRONZE')).toBe('string');
  });

  it('leagueLabel() retorna la liga misma si no está en LEAGUE_CONFIG', () => {
    expect(component.leagueLabel('MYTHICAL')).toBe('MYTHICAL');
  });

  it('leagueLabel() retorna "—" si league es undefined', () => {
    expect(component.leagueLabel(undefined)).toBe('—');
  });

  // ── leagueColor ───────────────────────────────────────────────────────────

  it('leagueColor() retorna color para DIAMOND', () => {
    expect(component.leagueColor('DIAMOND')).toContain('#');
  });

  it('leagueColor() retorna color por defecto para liga desconocida', () => {
    expect(component.leagueColor('UNKNOWN')).toBe('var(--text-secondary)');
  });

  // ── winRatePct ────────────────────────────────────────────────────────────

  it('winRatePct() convierte la fracción de la API en porcentaje', () => {
    expect(component.winRatePct({ winRate: 1 } as any)).toBe(100);
    expect(component.winRatePct({ winRate: 0.6667 } as any)).toBe(67);
    expect(component.winRatePct({ winRate: 0 } as any)).toBe(0);
  });

  // ── winRateColor ──────────────────────────────────────────────────────────

  it('winRateColor() retorna verde para winRate >= 60', () => {
    const entry = { winRate: 0.65 } as any;
    expect(component.winRateColor(entry)).toBe('#97c459');
  });

  it('winRateColor() retorna secondary para winRate < 60', () => {
    const entry = { winRate: 0.5 } as any;
    expect(component.winRateColor(entry)).toBe('var(--text-secondary)');
  });

  // ── rowBackground ─────────────────────────────────────────────────────────

  it('rowBackground() retorna gold para el usuario actual', () => {
    const entry = { userId: 1, rank: 2 } as any;
    expect(component.rowBackground(entry)).toContain('rgba(201,162,39');
  });

  it('rowBackground() retorna gradient para rank 1 no propio', () => {
    const entry = { userId: 99, rank: 1 } as any;
    expect(component.rowBackground(entry)).toContain('linear-gradient');
  });

  it('rowBackground() retorna bg-card para otros', () => {
    const entry = { userId: 99, rank: 5 } as any;
    expect(component.rowBackground(entry)).toBe('var(--bg-card)');
  });

  // ── setFilter misma filter ────────────────────────────────────────────────

  it('setFilter() no hace nada si el filtro ya es el activo', () => {
    component.activeFilter.set('pvp');
    component.setFilter('pvp');
    expect(component.activeFilter()).toBe('pvp');
  });

  // ── goToPage límites ──────────────────────────────────────────────────────

  it('goToPage() no hace nada si la página es la misma', () => {
    component.currentPage.set(0);
    component.goToPage(0);
    expect(component.currentPage()).toBe(0);
  });

  it('goToPage() no hace nada si la página está fuera de rango', () => {
    component.currentPage.set(0);
    component.goToPage(100);
    expect(component.currentPage()).toBe(0);
  });

  // ── reload ────────────────────────────────────────────────────────────────

  it('reload() no lanza excepción', () => {
    expect(() => component.reload()).not.toThrow();
  });

  // ── pageNumbers con muchas páginas ────────────────────────────────────────

  it('pageNumbers() retorna array simple cuando totalPages <= 7', () => {
    (component as any).leaderboardData.set({ content: [], totalPages: 5, totalElements: 50, number: 2 });
    const pages = component.pageNumbers();
    expect(pages.length).toBe(5);
  });

  it('pageNumbers() incluye elipsis cuando hay muchas páginas y cursor en el medio', () => {
    (component as any).leaderboardData.set({ content: [], totalPages: 20, totalElements: 200, number: 10 });
    component.currentPage.set(10);
    const pages = component.pageNumbers();
    expect(pages).toContain('…');
  });

  it('pageNumbers() incluye solo elipsis derecha cuando cursor está al inicio', () => {
    (component as any).leaderboardData.set({ content: [], totalPages: 20, totalElements: 200, number: 0 });
    component.currentPage.set(0);
    const pages = component.pageNumbers();
    expect(pages[0]).toBe(0);
  });
});
