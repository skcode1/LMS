import React, { useCallback, useEffect, useRef, useState } from 'react';

const INTRO_SEEN_KEY = 'virex_intro_seen';
const CLIP_DURATION_FALLBACK_SEC = 4.04;
const SETTLED_HOLD_MS = 250;
const FADE_DURATION_MS = 450;
const FAILSAFE_TIMEOUT_MS = 8000;

export const DESKTOP_VIDEO_URL =
  'https://d2ol7oe51mr4n9.cloudfront.net/user_38xzZboKViGWJOttwIXH07lWA1P/409763c0-95f4-49d3-a601-dc564d55072b.mp4';
export const MOBILE_VIDEO_URL =
  'https://d2ol7oe51mr4n9.cloudfront.net/user_38xzZboKViGWJOttwIXH07lWA1P/b3718419-7a0a-478d-bfb0-0ff8bef7f3f7.mp4';
export const POSTER_URL =
  'https://d2ol7oe51mr4n9.cloudfront.net/user_38xzZboKViGWJOttwIXH07lWA1P/2307e4bf-be39-42b4-b579-e168aeccabf0.jpg';

function computeStageLayout(vw, vh) {
  const safeW = Math.max(320, vw || 1280);
  const safeH = Math.max(480, vh || 720);
  const isWide = safeW >= 768 && safeW > safeH;

  if (isWide) {
    const scale = Math.max(safeW / 1920, safeH / 1080);
    const clipWidth = 1920 * scale;
    const clipHeight = 1080 * scale;
    const clipTop = (safeH - clipHeight) / 2;
    const edgePx = clipTop + 0.448 * clipHeight;
    return {
      isWide: true,
      edgePx,
      videoLeft: (safeW - clipWidth) / 2,
      videoTop: clipTop,
      videoWidth: clipWidth,
      videoHeight: clipHeight,
    };
  }

  const clipWidth = safeW * 1.55;
  const clipHeight = (clipWidth * 1080) / 1920;
  const edgePx = safeH * 0.36;
  const videoLeft = safeW * 0.5 - clipWidth * 0.4;
  const videoTop = edgePx - clipHeight * 0.448;
  return {
    isWide: false,
    edgePx,
    videoLeft,
    videoTop,
    videoWidth: clipWidth,
    videoHeight: clipHeight,
  };
}

function shouldDisplayIntroInitially() {
  if (typeof window === 'undefined') return false;
  try {
    if (window.sessionStorage?.getItem(INTRO_SEEN_KEY) === '1') {
      return false;
    }
    if (
      typeof window.matchMedia === 'function' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches
    ) {
      window.sessionStorage?.setItem(INTRO_SEEN_KEY, '1');
      return false;
    }
  } catch {
    return true;
  }
  return true;
}

export default function FreightIntroOverlay() {
  const [visible, setVisible] = useState(shouldDisplayIntroInitially);
  const [videoReady, setVideoReady] = useState(false);
  const [fadingOut, setFadingOut] = useState(false);
  const [progress, setProgress] = useState(0);
  const [settled, setSettled] = useState(false);
  const [videoSrc, setVideoSrc] = useState(() =>
    typeof window !== 'undefined' && window.innerWidth <= 900 ? MOBILE_VIDEO_URL : DESKTOP_VIDEO_URL
  );
  const [stage, setStage] = useState(() =>
    typeof window !== 'undefined'
      ? computeStageLayout(window.innerWidth, window.innerHeight)
      : computeStageLayout(1280, 720)
  );

  const videoRef = useRef(null);
  const dismissedRef = useRef(false);
  const exitScheduledRef = useRef(false);
  const holdTimerRef = useRef(null);
  const fadeTimerRef = useRef(null);

  const markSeen = useCallback(() => {
    try {
      window.sessionStorage?.setItem(INTRO_SEEN_KEY, '1');
    } catch {
      // Ignore storage failures in restricted contexts
    }
  }, []);

  const dismiss = useCallback(
    (immediate = false) => {
      if (dismissedRef.current) return;
      dismissedRef.current = true;
      markSeen();
      if (holdTimerRef.current !== null) {
        window.clearTimeout(holdTimerRef.current);
        holdTimerRef.current = null;
      }
      if (immediate) {
        setVisible(false);
        return;
      }
      setFadingOut(true);
      fadeTimerRef.current = window.setTimeout(() => {
        setVisible(false);
      }, FADE_DURATION_MS);
    },
    [markSeen]
  );

  const scheduleSettledExit = useCallback(() => {
    if (exitScheduledRef.current || dismissedRef.current) return;
    exitScheduledRef.current = true;
    setSettled(true);
    setProgress(1);
    holdTimerRef.current = window.setTimeout(() => {
      dismiss(false);
    }, SETTLED_HOLD_MS);
  }, [dismiss]);

  const handleVideoReady = useCallback(() => {
    const video = videoRef.current;
    if (video) {
      video.muted = true;
      video.playbackRate = 1.0;
      const playPromise = typeof video.play === 'function' ? video.play() : null;
      if (playPromise && typeof playPromise.catch === 'function') {
        playPromise.catch(() => {});
      }
    }
    setVideoReady(true);
  }, []);

  useEffect(() => {
    if (!visible) return undefined;

    const handleResize = () => {
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      setStage(computeStageLayout(vw, vh));
      setVideoSrc(vw <= 900 ? MOBILE_VIDEO_URL : DESKTOP_VIDEO_URL);
    };

    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        dismiss(true);
      }
    };

    window.addEventListener('resize', handleResize);
    window.addEventListener('keydown', handleKeyDown);

    const video = videoRef.current;
    if (video) {
      video.muted = true;
      video.playbackRate = 1.0;
      if (video.readyState >= 2) {
        handleVideoReady();
      } else {
        const playPromise = typeof video.play === 'function' ? video.play() : null;
        if (playPromise && typeof playPromise.catch === 'function') {
          playPromise.catch(() => {});
        }
      }
    }

    const failSafeTimer = window.setTimeout(() => {
      dismiss(false);
    }, FAILSAFE_TIMEOUT_MS);

    return () => {
      window.removeEventListener('resize', handleResize);
      window.removeEventListener('keydown', handleKeyDown);
      window.clearTimeout(failSafeTimer);
      if (holdTimerRef.current !== null) {
        window.clearTimeout(holdTimerRef.current);
      }
      if (fadeTimerRef.current !== null) {
        window.clearTimeout(fadeTimerRef.current);
      }
    };
  }, [visible, dismiss, handleVideoReady]);

  useEffect(() => {
    if (!visible || !videoReady) return undefined;

    let rafId = null;

    const tick = () => {
      if (dismissedRef.current) return;
      const video = videoRef.current;
      if (!video) return;

      const duration =
        Number.isFinite(video.duration) && video.duration > 0
          ? video.duration
          : CLIP_DURATION_FALLBACK_SEC;
      const current = Number.isFinite(video.currentTime) ? video.currentTime : 0;
      const p = Math.max(0, Math.min(1, current / duration));

      setProgress(p);
      if (p >= 0.92) {
        setSettled(true);
      }
      if (video.ended || current >= duration - 0.04) {
        scheduleSettledExit();
        return;
      }

      rafId = window.requestAnimationFrame(tick);
    };

    rafId = window.requestAnimationFrame(tick);

    return () => {
      if (rafId !== null) {
        window.cancelAnimationFrame(rafId);
      }
    };
  }, [visible, videoReady, scheduleSettledExit]);

  if (!visible) {
    return null;
  }

  const statusProgress = Math.min(100, Math.round(progress * 100));

  return (
    <div
      role="region"
      aria-label="VIREX LOGI Freight Motion Intro"
      data-testid="freight-intro-overlay"
      className="fixed inset-0 z-50 overflow-hidden select-none"
      style={{
        '--edge-px': `${stage.edgePx}px`,
        background: `linear-gradient(to bottom, #FFFFFF 0px, #FFFFFF ${stage.edgePx}px, #111111 ${stage.edgePx}px, #111111 100%)`,
        opacity: fadingOut ? 0 : 1,
        transition: `opacity ${FADE_DURATION_MS}ms ease-out`,
        pointerEvents: fadingOut ? 'none' : 'auto',
      }}
    >
      {/* Top-left VIREX LOGI chrome + live manifest progress */}
      <div className="absolute top-5 left-6 z-30 flex flex-col gap-1.5">
        <div className="flex items-center gap-2.5">
          <span className="inline-flex h-7 w-7 items-center justify-center rounded-md bg-[#0C2A3A] text-[#F7FAF7] font-mono text-[11px] font-bold tracking-tight">
            VL
          </span>
          <span className="text-xs font-bold tracking-[0.18em] uppercase text-[#111111]">
            VIREX LOGI
          </span>
        </div>
        <div className="px-2.5 py-1 rounded-md bg-[#F7FAF7] border border-[#C8D4C8] text-[#0C2A3A] font-mono text-[10px] font-medium tracking-wider uppercase tabular-nums">
          LOADING CORRIDOR MANIFEST · {String(statusProgress).padStart(2, '0')}%
        </div>
      </div>

      {/* Settled reveal (3.75s -> 4.04s): giant VIREX LOGI display lettering behind truck on --edge-px */}
      <div
        aria-hidden="true"
        data-testid="intro-settled-wordmark"
        className="absolute inset-x-0 z-10 flex justify-center pointer-events-none overflow-hidden"
        style={{
          top: `${Math.max(0, stage.edgePx - (stage.isWide ? 94 : 52))}px`,
          opacity: settled ? 1 : 0,
          transform: settled ? 'translate3d(0, 0, 0)' : 'translate3d(0, 20px, 0)',
          transition: 'opacity 320ms ease-out, transform 320ms ease-out',
          mixBlendMode: 'darken',
        }}
      >
        <span
          className="font-bold uppercase tracking-[-0.04em] leading-none whitespace-nowrap"
          style={{
            color: '#E9E9E9',
            fontSize: stage.isWide ? 'clamp(4.5rem, 11.5vw, 11rem)' : 'clamp(2.75rem, 15vw, 4.5rem)',
          }}
        >
          VIREX LOGI
        </span>
      </div>

      {/* Full-motion 4.04s muted inline reach-stacker clip (1.0x speed, no opacity fade on <video>) */}
      <video
        ref={videoRef}
        src={videoSrc}
        poster={POSTER_URL}
        muted
        playsInline
        preload="auto"
        onLoadedData={handleVideoReady}
        onCanPlay={handleVideoReady}
        onEnded={scheduleSettledExit}
        onError={() => dismiss(false)}
        className="absolute z-20 max-w-none pointer-events-none"
        style={{
          left: `${stage.videoLeft}px`,
          top: `${stage.videoTop}px`,
          width: `${stage.videoWidth}px`,
          height: `${stage.videoHeight}px`,
          objectFit: 'cover',
        }}
      />

      {/* Lower dark ground band settled status bar + skip control */}
      <div className="absolute inset-x-0 bottom-6 z-30 px-6 flex flex-col sm:flex-row items-center justify-between gap-4">
        <div className="hidden sm:block w-28" aria-hidden="true" />

        <div
          data-testid="intro-status-lockup"
          className="w-full max-w-sm bg-[#0C2A3A]/95 border border-[#C8D4C8]/35 rounded-xl px-4 py-2.5 text-center shadow-lg"
          style={{
            opacity: settled ? 1 : 0.85,
            transform: settled ? 'translateY(0)' : 'translateY(16px)',
            transition: 'opacity 320ms ease-out, transform 320ms ease-out',
          }}
        >
          <div className="flex items-center justify-center gap-2 text-[11px] font-semibold tracking-[0.16em] uppercase text-[#F7FAF7]">
            <span>VIREX LOGI</span>
            <span className="text-[#C8D4C8]">·</span>
            <span className="font-mono text-[10px] text-[#E2E9E2]">
              FREIGHT &amp; INVENTORY CONTROL PLANE
            </span>
          </div>
          <div className="mt-2 w-full h-1 rounded-full bg-[#16445C] overflow-hidden">
            <div
              className="h-full rounded-full transition-all duration-100"
              style={{
                width: `${statusProgress}%`,
                background: 'linear-gradient(90deg, #E2E9E2 0%, #2F63FF 100%)',
              }}
            />
          </div>
        </div>

        <button
          type="button"
          onClick={() => dismiss(true)}
          className="border border-[#C8D4C8] bg-[#F7FAF7] hover:bg-[#EDF2ED] text-[#0C2A3A] text-xs font-medium tracking-wider uppercase px-3 py-1.5 rounded-lg transition-colors cursor-pointer"
        >
          SKIP INTRO
        </button>
      </div>
    </div>
  );
}
