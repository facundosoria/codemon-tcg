import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ProfileInfoComponent } from './profile-info.component';
import { ProfileService } from '../services/profile.service';
import { AuthService } from '../../auth/shared/auth.service';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of, throwError } from 'rxjs';
import { signal } from '@angular/core';
import { Subject } from 'rxjs';

function makeProfile() {
  return {
    username: 'ash',
    avatarUrl: null,
    rankingPoints: 1200,
    pointsToNextLeague: 300,
    league: 'SILVER',
    recentGames: [
      { id: 1, result: 'WIN',  opponentUsername: 'misty', createdAt: new Date().toISOString() },
      { id: 2, result: 'LOSS', opponentUsername: 'brock', createdAt: new Date().toISOString() },
    ],
  } as any;
}

describe('ProfileInfoComponent', () => {
  let fixture: ComponentFixture<ProfileInfoComponent>;
  let component: ProfileInfoComponent;
  let profileSpy: jasmine.SpyObj<ProfileService>;
  let queryParamSubject: Subject<any>;

  beforeEach(async () => {
    queryParamSubject = new Subject();
    profileSpy = jasmine.createSpyObj('ProfileService', ['getMyProfile', 'getPublicProfile', 'updateUsername', 'updateAvatar']);
    profileSpy.getMyProfile.and.returnValue(of(makeProfile()));
    profileSpy.getPublicProfile.and.returnValue(of({ username: 'misty', avatarUrl: null } as any));

    const authSpy = jasmine.createSpyObj('AuthService', ['patchCurrentUser'], {
      currentUser$: of(null),
    });

    await TestBed.configureTestingModule({
      imports: [ProfileInfoComponent],
      providers: [
        provideRouter([]),
        provideTranslateService(),
        { provide: ProfileService, useValue: profileSpy },
        { provide: AuthService, useValue: authSpy },
        {
          provide: ActivatedRoute,
          useValue: { queryParamMap: queryParamSubject.asObservable() },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ProfileInfoComponent);
    component = fixture.componentInstance;
    // Trigger the constructor subscription
    queryParamSubject.next({ get: () => null }); // no ?user param → load my profile
    fixture.detectChanges();
  });

  it('should be created', () => { expect(component).toBeTruthy(); });

  it('rankProgress() returns 0 when profile is null', () => {
    // Before profile loads fully
    component.profile.set(null);
    expect(component.rankProgress()).toBe(0);
  });

  it('rankProgress() returns percentage when profile is set', () => {
    component.profile.set(makeProfile());
    expect(component.rankProgress()).toBeGreaterThan(0);
  });

  it('filterActual defaults to "todas"', () => {
    expect(component.filterActual()).toBe('todas');
  });

  it('cambiarFiltro() updates filterActual', () => {
    component.cambiarFiltro('victoria');
    expect(component.filterActual()).toBe('victoria');
  });

  it('partidasFiltradas() returns all games when filter is "todas"', () => {
    component.profile.set(makeProfile());
    component.cambiarFiltro('todas');
    expect(component.partidasFiltradas().length).toBe(2);
  });

  it('partidasFiltradas() filters to WIN games', () => {
    component.profile.set(makeProfile());
    component.cambiarFiltro('victoria');
    expect(component.partidasFiltradas().every((g: any) => g.result === 'WIN')).toBe(true);
  });

  it('displayAvatar() returns avatarPreview when set', () => {
    component.avatarPreview.set('data:img/png;base64,abc');
    expect(component.displayAvatar()).toBe('data:img/png;base64,abc');
  });

  it('loads public profile when ?user param is present', () => {
    queryParamSubject.next({ get: (k: string) => k === 'user' ? 'misty' : null });
    expect(profileSpy.getPublicProfile).toHaveBeenCalledWith('misty');
  });

  it('sets error when getMyProfile fails', () => {
    profileSpy.getMyProfile.and.returnValue(throwError(() => new Error('fail')));
    queryParamSubject.next({ get: () => null });
    expect(component.error()).not.toBeNull();
  });

  // ── ramas adicionales ──────────────────────────────────────────────────────

  it('sets error when getPublicProfile fails', () => {
    profileSpy.getPublicProfile.and.returnValue(throwError(() => new Error('fail')));
    queryParamSubject.next({ get: (k: string) => k === 'user' ? 'ash' : null });
    expect(component.error()).not.toBeNull();
  });

  it('partidasFiltradas() returns derrota/LOSS games', () => {
    component.profile.set(makeProfile());
    component.cambiarFiltro('derrota');
    expect(component.partidasFiltradas().every((g: any) => g.result === 'LOSS')).toBeTrue();
  });

  it('partidasFiltradas() returns empty for empate when no draws', () => {
    component.profile.set(makeProfile());
    component.cambiarFiltro('empate');
    expect(component.partidasFiltradas()).toEqual([]);
  });

  it('displayAvatar() returns profile avatarUrl when no preview', () => {
    component.avatarPreview.set(null);
    component.profile.set({ ...makeProfile(), avatarUrl: '/img/avatar.png' });
    expect(component.displayAvatar()).toBe('/img/avatar.png');
  });

  it('displayAvatar() returns null when profile is null and no preview', () => {
    component.avatarPreview.set(null);
    component.profile.set(null);
    expect(component.displayAvatar()).toBeNull();
  });

  it('openAvatarPicker() sets avatarModalOpen to true', () => {
    component.openAvatarPicker();
    expect(component.avatarModalOpen()).toBeTrue();
  });

  it('closeAvatarPicker() does nothing when avatarSaving is true', () => {
    component.avatarModalOpen.set(true);
    component.avatarSaving.set(true);
    component.closeAvatarPicker();
    expect(component.avatarModalOpen()).toBeTrue();
  });

  it('closeAvatarPicker() closes when not saving', () => {
    component.avatarModalOpen.set(true);
    component.avatarSaving.set(false);
    component.closeAvatarPicker();
    expect(component.avatarModalOpen()).toBeFalse();
  });

  it('onAvatarChosen() closes modal when same as current', () => {
    component.profile.set({ ...makeProfile(), avatarUrl: '/img/same.png' });
    component.avatarModalOpen.set(true);
    component.onAvatarChosen('/img/same.png');
    expect(component.avatarModalOpen()).toBeFalse();
  });

  it('onAvatarChosen() saves when url differs', () => {
    (profileSpy as any).updateAvatar = jasmine.createSpy('updateAvatar').and.returnValue(of({}));
    component.profile.set({ ...makeProfile(), avatarUrl: '/img/old.png' });
    component.onAvatarChosen('/img/new.png');
    expect((profileSpy as any).updateAvatar).toHaveBeenCalledWith('/img/new.png');
  });

  it('saveAvatar() handles error and clears preview', () => {
    (profileSpy as any).updateAvatar = jasmine.createSpy('updateAvatar').and.returnValue(throwError(() => new Error('fail')));
    component.profile.set(makeProfile());
    component.onAvatarChosen('/img/new.png');
    expect(component.avatarSaving()).toBeFalse();
    expect(component.avatarPreview()).toBeNull();
  });

  it('startEditUsername() opens editing mode', () => {
    component.startEditUsername();
    expect(component.editingUsername()).toBeTrue();
    expect(component.usernameError()).toBeNull();
  });

  it('cancelEditUsername() resets to current username', () => {
    component.profile.set(makeProfile());
    component.usernameInput.set('changed');
    component.cancelEditUsername();
    expect(component.usernameInput()).toBe('ash');
    expect(component.editingUsername()).toBeFalse();
  });

  it('saveUsername() closes editing if value is same as profile', () => {
    component.profile.set(makeProfile());
    component.usernameInput.set('ash');
    component.saveUsername();
    expect(component.editingUsername()).toBeFalse();
  });

  it('saveUsername() closes editing if value is empty', () => {
    component.profile.set(makeProfile());
    component.usernameInput.set('  ');
    component.saveUsername();
    expect(component.editingUsername()).toBeFalse();
  });

  it('saveUsername() saves new username successfully', () => {
    (profileSpy as any).updateUsername = jasmine.createSpy('updateUsername').and.returnValue(of({}));
    component.profile.set(makeProfile());
    component.usernameInput.set('newash');
    component.saveUsername();
    expect(component.editingUsername()).toBeFalse();
    expect(component.profile()?.username).toBe('newash');
  });

  it('saveUsername() sets error on 409 conflict', () => {
    (profileSpy as any).updateUsername = jasmine.createSpy('updateUsername').and.returnValue(throwError(() => ({ status: 409 })));
    component.profile.set(makeProfile());
    component.usernameInput.set('taken');
    component.saveUsername();
    expect(component.usernameError()).not.toBeNull();
  });

  it('saveUsername() sets error on other error', () => {
    (profileSpy as any).updateUsername = jasmine.createSpy('updateUsername').and.returnValue(throwError(() => ({ status: 500 })));
    component.profile.set(makeProfile());
    component.usernameInput.set('savefail');
    component.saveUsername();
    expect(component.usernameError()).not.toBeNull();
  });

  it('winRatePct() returns 0% when total is 0', () => {
    const p = { wins: 0, losses: 0, draws: 0 } as any;
    expect(component.winRatePct(p)).toBe('0%');
  });

  it('winRatePct() returns percentage', () => {
    const p = { wins: 3, losses: 1, draws: 0 } as any;
    expect(component.winRatePct(p)).toBe('75%');
  });

  it('winRatePct() no cuenta los empates', () => {
    const p = { wins: 3, losses: 1, draws: 4 } as any;
    expect(component.winRatePct(p)).toBe('75%');
  });

  it('winRatePct() works with PublicProfile (no draws)', () => {
    const p = { wins: 2, losses: 2 } as any; // no draws field
    expect(component.winRatePct(p)).toBe('50%');
  });

  it('winRateState() returns bad when total is 0', () => {
    const p = { wins: 0, losses: 0, draws: 0 } as any;
    expect(component.winRateState(p)).toBe('bad');
  });

  it('winRateState() returns good when winRate >= 50%', () => {
    const p = { wins: 5, losses: 5, draws: 0 } as any;
    expect(component.winRateState(p)).toBe('good');
  });

  it('winRateState() returns mid when winRate between 30% and 50%', () => {
    const p = { wins: 3, losses: 7, draws: 0 } as any;
    expect(component.winRateState(p)).toBe('mid');
  });

  it('winRateState() returns bad when winRate < 30%', () => {
    const p = { wins: 1, losses: 9, draws: 0 } as any;
    expect(component.winRateState(p)).toBe('bad');
  });

  it('formatUsername() capitalizes words', () => {
    expect(component.formatUsername('ash_ketchum')).toBe('Ash Ketchum');
  });

  it('goBackToMyProfile() navigates to profile info', () => {
    const router = TestBed.inject(Router);
    spyOn(router, 'navigate');
    component.goBackToMyProfile();
    expect(router.navigate).toHaveBeenCalledWith(['/launcher/profile/info']);
  });
});
