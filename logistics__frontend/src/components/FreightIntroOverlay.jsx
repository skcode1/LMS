import React, { useCallback, useEffect, useRef, useState } from 'react';

const INTRO_SEEN_KEY = 'virex_intro_seen';
const CLIP_DURATION_FALLBACK_SEC = 4.04;
const ACT2_TRIGGER_VIDEO_SEC = 3.7;
const ACT2_MOTION_START_SEC = 3.75;
const ACT2_MOTION_END_SEC = 5.65;
const ACT2_EXIT_SEC = 5.85;
const FADE_DURATION_MS = 550;
const FAILSAFE_TIMEOUT_MS = 11000;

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
  const [sequenceStarted, setSequenceStarted] = useState(false);
  const [fadingOut, setFadingOut] = useState(false);
  const [timelineSec, setTimelineSec] = useState(0);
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
  const readyHandledRef = useRef(false);
  const act2AnchorMsRef = useRef(null);
  const videoLockedRef = useRef(false);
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

  const handleVideoReady = useCallback(() => {
    if (readyHandledRef.current || dismissedRef.current) return;
    readyHandledRef.current = true;

    const video = videoRef.current;
    if (!video) {
      setSequenceStarted(true);
      return;
    }

    video.muted = true;
    video.playbackRate = 1.0;

    const playResult = typeof video.play === 'function' ? video.play() : null;
    if (playResult && typeof playResult.then === 'function') {
      playResult
        .then(() => {
          if (!dismissedRef.current) {
            setSequenceStarted(true);
          }
        })
        .catch(() => {
          if (!dismissedRef.current) {
            setSequenceStarted(true);
          }
        });
    } else {
      setSequenceStarted(true);
    }
  }, []);

  const handleVideoEnded = useCallback(() => {
    const video = videoRef.current;
    if (video) {
      const duration =
        Number.isFinite(video.duration) && video.duration > 0
          ? video.duration
          : CLIP_DURATION_FALLBACK_SEC;
      if (!videoLockedRef.current) {
        videoLockedRef.current = true;
        if (typeof video.pause === 'function') {
          video.pause();
        }
        try {
          video.currentTime = Math.max(0, duration - 0.02);
        } catch {
          // Ignore seek errors in synthetic DOM tests
        }
      }
    }
    if (act2AnchorMsRef.current === null) {
      const now = typeof performance !== 'undefined' ? performance.now() : Date.now();
      act2AnchorMsRef.current = now - (CLIP_DURATION_FALLBACK_SEC - ACT2_TRIGGER_VIDEO_SEC) * 1000;
    }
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
      }
    }

    const failSafeTimer = window.setTimeout(() => {
      dismiss(false);
    }, FAILSAFE_TIMEOUT_MS);

    return () => {
      window.removeEventListener('resize', handleResize);
      window.removeEventListener('keydown', handleKeyDown);
      window.clearTimeout(failSafeTimer);
      if (fadeTimerRef.current !== null) {
        window.clearTimeout(fadeTimerRef.current);
      }
    };
  }, [visible, dismiss, handleVideoReady]);

  useEffect(() => {
    if (!visible || !sequenceStarted) return undefined;

    let rafId = null;

    const tick = (nowTs) => {
      if (dismissedRef.current) return;
      const video = videoRef.current;
      if (!video) return;

      const now = nowTs || (typeof performance !== 'undefined' ? performance.now() : Date.now());
      const duration =
        Number.isFinite(video.duration) && video.duration > 0
          ? video.duration
          : CLIP_DURATION_FALLBACK_SEC;
      const current = Number.isFinite(video.currentTime) ? video.currentTime : 0;

      // Pause and hold on the final settled truck frame once the clip completes
      if (!videoLockedRef.current && (video.ended || current >= duration - 0.02)) {
        videoLockedRef.current = true;
        if (typeof video.pause === 'function') {
          video.pause();
        }
        try {
          video.currentTime = Math.max(0, duration - 0.02);
        } catch {
          // Ignore seek errors on synthetic media objects
        }
      }

      if (act2AnchorMsRef.current === null && (current >= ACT2_TRIGGER_VIDEO_SEC || video.ended)) {
        act2AnchorMsRef.current = now - Math.max(0, current - ACT2_TRIGGER_VIDEO_SEC) * 1000;
      }

      const nextSec =
        act2AnchorMsRef.current !== null
          ? ACT2_TRIGGER_VIDEO_SEC + Math.max(0, (now - act2AnchorMsRef.current) / 1000)
          : Math.min(duration, Math.max(0, current));

      setTimelineSec(nextSec);

      if (nextSec >= ACT2_EXIT_SEC) {
        dismiss(false);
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
  }, [visible, sequenceStarted, dismiss]);

  if (!visible) {
    return null;
  }

  const isAct2 = timelineSec >= ACT2_TRIGGER_VIDEO_SEC;
  const act2Raw = Math.max(
    0,
    Math.min(1, (timelineSec - ACT2_MOTION_START_SEC) / (ACT2_MOTION_END_SEC - ACT2_MOTION_START_SEC))
  );
  const act2Eased = 1 - Math.pow(1 - act2Raw, 3);

  const hudPercent = !isAct2
    ? Math.min(75, Math.round((timelineSec / ACT2_MOTION_START_SEC) * 75))
    : Math.min(100, 75 + Math.round(act2Raw * 25));
  const systemReady = hudPercent >= 100 || timelineSec >= ACT2_MOTION_END_SEC;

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
      {/* Top-left VIREX LOGI mark & top-right SKIP INTRO control */}
      <div className="absolute top-5 left-6 z-40 flex items-center gap-2.5">
        <span className="inline-flex h-7 w-7 items-center justify-center rounded-md bg-[#0C2A3A] text-[#F7FAF7] font-mono text-[11px] font-bold tracking-tight">
          VL
        </span>
        <span className="text-xs font-bold tracking-[0.18em] uppercase text-[#111111]">
          VIREX LOGI
        </span>
      </div>

      <button
        type="button"
        onClick={() => dismiss(true)}
        className="absolute top-5 right-6 z-40 border border-[#C8D4C8] bg-[#F7FAF7] hover:bg-[#EDF2ED] text-[#0C2A3A] text-xs font-medium tracking-wider uppercase px-3 py-1.5 rounded-lg transition-colors cursor-pointer"
      >
        SKIP INTRO
      </button>

      {/* Act 2 (3.75s -> 5.65s): Giant VIREX LOGI letters sliding across behind the settled truck */}
      <div
        aria-hidden="true"
        data-testid="intro-settled-wordmark"
        className="absolute inset-x-0 z-10 flex justify-center pointer-events-none overflow-hidden"
        style={{
          top: `${Math.max(0, stage.edgePx - (stage.isWide ? 94 : 52))}px`,
          opacity: isAct2 ? Math.min(1, 0.12 + act2Eased * 0.88) : 0,
          transform: `translate3d(${(1 - act2Eased) * 140}px, ${(1 - act2Eased) * 10}px, 0)`,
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

      {/* Act 1 (0.00s -> 4.04s) + Final settled hold on last frame through 5.85s */}
      <video
        ref={videoRef}
        src={videoSrc}
        poster={POSTER_URL}
        muted
        playsInline
        preload="auto"
        onLoadedData={handleVideoReady}
        onCanPlay={handleVideoReady}
        onEnded={handleVideoEnded}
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

      {/* Lower #111111 Band: Architectural Two-Zone Editorial Grid */}
      <div
        className="absolute inset-x-0 bottom-0 z-30 pointer-events-none"
        style={{ top: `${stage.edgePx}px` }}
      >
        <div className="max-w-[1200px] mx-auto px-[clamp(1.25rem,4vw,3rem)] flex flex-col justify-between h-full py-7 sm:py-10">
          {/* Upper Band Zone — Editorial 3-Column Capability Layout */}
          <div
            data-testid="intro-editorial-columns"
            className="grid grid-cols-1 md:grid-cols-3 gap-6 md:gap-0 md:divide-x md:divide-[#F7FAF7]/12 pt-4 sm:pt-6"
            style={{
              opacity: isAct2 ? act2Eased : 0,
              transform: `translate3d(0, ${(1 - act2Eased) * 14}px, 0)`,
            }}
          >
            <div className="md:pr-8">
              <div className="text-[11px] font-mono tracking-[0.08em] text-[#E2E9E2]/50 tabular-nums">
                01 / Inventory
              </div>
              <h2 className="text-[15px] font-medium text-[#F7FAF7] mt-1.5">
                Live warehouse stock &amp; SKU reservations
              </h2>
              <p className="text-[13px] leading-relaxed text-[#E2E9E2]/65 mt-1">
                Every order reserves stock atomically across regional hubs.
              </p>
            </div>

            <div className="hidden md:block md:px-8">
              <div className="text-[11px] font-mono tracking-[0.08em] text-[#E2E9E2]/50 tabular-nums">
                02 / Transit
              </div>
              <h2 className="text-[15px] font-medium text-[#F7FAF7] mt-1.5">
                Corridor dispatch &amp; arrival windows
              </h2>
              <p className="text-[13px] leading-relaxed text-[#E2E9E2]/65 mt-1">
                Real-time fleet assignment with probabilistic ETA tracking.
              </p>
            </div>

            <div className="hidden md:block md:pl-8">
              <div className="text-[11px] font-mono tracking-[0.08em] text-[#E2E9E2]/50 tabular-nums">
                03 / Accountability
              </div>
              <h2 className="text-[15px] font-medium text-[#F7FAF7] mt-1.5">
                Verified handoffs &amp; tamper-evident logs
              </h2>
              <p className="text-[13px] leading-relaxed text-[#E2E9E2]/65 mt-1">
                Role-scoped access with permanent audit history at every stop.
              </p>
            </div>
          </div>

          {/* Lower Band Anchor — 2px Edge Progress Line + 1px Hairline Footer */}
          <div data-testid="intro-footer-anchor" className="w-full">
            <div className="h-[2px] w-full bg-[#F7FAF7]/10 overflow-hidden -mt-[1px]">
              <div
                data-testid="intro-progress-hairline"
                className="h-full bg-[#E2E9E2] transition-all duration-100"
                style={{ width: `${hudPercent}%` }}
              />
            </div>
            <div className="pt-5 border-t border-[#F7FAF7]/14 flex items-center justify-between gap-4">
              <div className="flex items-center gap-2">
                <span className="text-sm font-semibold tracking-[-0.02em] text-[#F7FAF7]">
                  VIREX LOGI
                </span>
                <span className="text-[#E2E9E2]/40 hidden sm:inline">·</span>
                <span className="text-xs text-[#E2E9E2]/60 hidden sm:inline">
                  Freight &amp; warehouse operations
                </span>
              </div>
              <div
                data-testid="intro-telemetry-badge"
                className="font-mono tabular-nums text-xs text-[#E2E9E2]/75"
              >
                {systemReady ? 'Workspace ready' : `Preparing workspace · ${hudPercent}%`}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
