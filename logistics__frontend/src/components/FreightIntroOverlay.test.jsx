import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, act } from '@testing-library/react';
import FreightIntroOverlay, {
  DESKTOP_VIDEO_URL,
  MOBILE_VIDEO_URL,
  POSTER_URL,
} from './FreightIntroOverlay';

function createMemoryStorage() {
  let store = {};
  return {
    getItem: (k) => (Object.prototype.hasOwnProperty.call(store, k) ? store[k] : null),
    setItem: (k, v) => {
      store[k] = String(v);
    },
    clear: () => {
      store = {};
    },
    removeItem: (k) => {
      delete store[k];
    },
  };
}

describe('FreightIntroOverlay', () => {
  beforeEach(() => {
    Object.defineProperty(window, 'sessionStorage', {
      value: createMemoryStorage(),
      configurable: true,
    });
    window.innerWidth = 1440;
    window.innerHeight = 900;
    window.matchMedia = vi.fn().mockImplementation(() => ({
      matches: false,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    }));
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('waits for video readiness at 1.0x playbackRate and dismisses immediately on SKIP INTRO', () => {
    render(<FreightIntroOverlay />);

    const overlay = screen.getByTestId('freight-intro-overlay');
    expect(overlay).toBeInTheDocument();
    expect(screen.getByTestId('intro-telemetry-badge')).toHaveTextContent(
      'Preparing workspace · 0%'
    );
    expect(overlay.querySelector('.rounded-full')).toBeNull();

    const video = overlay.querySelector('video');
    expect(video).toBeTruthy();
    expect(video.getAttribute('src')).toBe(DESKTOP_VIDEO_URL);
    expect(video.getAttribute('poster')).toBe(POSTER_URL);
    expect(video.muted).toBe(true);
    expect(video.playbackRate).toBe(1);

    fireEvent.click(screen.getByRole('button', { name: /SKIP INTRO/i }));
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
    expect(window.sessionStorage.getItem('virex_intro_seen')).toBe('1');
  });

  it('holds settled truck frame through Act 2 (3.75s -> 5.85s), reveals letters/strip, and fades out cleanly', async () => {
    vi.useFakeTimers();
    render(<FreightIntroOverlay />);

    const overlay = screen.getByTestId('freight-intro-overlay');
    const video = overlay.querySelector('video');
    Object.defineProperty(video, 'duration', { value: 4.04, configurable: true });
    Object.defineProperty(video, 'currentTime', { value: 3.72, writable: true, configurable: true });
    video.play = vi.fn(() => Promise.resolve());
    video.pause = vi.fn();

    await act(async () => {
      fireEvent.loadedData(video);
      await Promise.resolve();
    });

    // Advance into Act 2 (4.04s -> clip ended, overlay still mounted holding settled frame)
    Object.defineProperty(video, 'ended', { value: true, configurable: true });
    video.currentTime = 4.04;
    fireEvent.ended(video);

    act(() => {
      vi.advanceTimersByTime(1000);
    });

    // At ~4.7s overlay is STILL visible while Act 2 wordmark & editorial columns animate
    expect(screen.getByTestId('freight-intro-overlay')).toBeInTheDocument();
    expect(Number(screen.getByTestId('intro-settled-wordmark').style.opacity)).toBeGreaterThan(0.5);
    expect(Number(screen.getByTestId('intro-editorial-columns').style.opacity)).toBeGreaterThan(0.5);
    expect(screen.getByText('01 / Inventory')).toBeInTheDocument();
    expect(screen.getByText('02 / Transit')).toBeInTheDocument();
    expect(screen.getByText('03 / Accountability')).toBeInTheDocument();
    expect(screen.getByText('Freight & warehouse operations')).toBeInTheDocument();

    // Advance past 5.65s -> Workspace ready, then past 5.85s -> fade-out starts
    act(() => {
      vi.advanceTimersByTime(1250);
    });
    expect(screen.getByTestId('intro-telemetry-badge')).toHaveTextContent('Workspace ready');
    expect(screen.getByTestId('intro-progress-hairline').style.width).toBe('100%');
    expect(screen.getByTestId('freight-intro-overlay').style.opacity).toBe('0');
    expect(window.sessionStorage.getItem('virex_intro_seen')).toBe('1');

    // Finish 550ms fade-out -> unmounted
    act(() => {
      vi.advanceTimersByTime(600);
    });
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
  });

  it('selects mobile video on narrow viewports and dismisses on Escape', () => {
    window.innerWidth = 480;
    window.innerHeight = 844;
    render(<FreightIntroOverlay />);

    const video = screen.getByTestId('freight-intro-overlay').querySelector('video');
    expect(video.getAttribute('src')).toBe(MOBILE_VIDEO_URL);

    fireEvent.keyDown(window, { key: 'Escape' });
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
    expect(window.sessionStorage.getItem('virex_intro_seen')).toBe('1');
  });

  it('skips immediately if already seen in sessionStorage or prefers-reduced-motion is set', () => {
    window.sessionStorage.setItem('virex_intro_seen', '1');
    const { unmount } = render(<FreightIntroOverlay />);
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
    unmount();

    window.sessionStorage.clear();
    window.matchMedia = vi.fn().mockImplementation(() => ({
      matches: true,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    }));
    render(<FreightIntroOverlay />);
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
    expect(window.sessionStorage.getItem('virex_intro_seen')).toBe('1');
  });

  it('fades out cleanly via video onError and 11000ms fail-safe timer', () => {
    vi.useFakeTimers();
    const { unmount } = render(<FreightIntroOverlay />);

    const video = screen.getByTestId('freight-intro-overlay').querySelector('video');
    fireEvent.error(video);
    expect(window.sessionStorage.getItem('virex_intro_seen')).toBe('1');

    act(() => {
      vi.advanceTimersByTime(600);
    });
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
    unmount();

    window.sessionStorage.clear();
    render(<FreightIntroOverlay />);
    act(() => {
      vi.advanceTimersByTime(11600);
    });
    expect(screen.queryByTestId('freight-intro-overlay')).not.toBeInTheDocument();
  });
});
