/**
 * La Clave v1.3.0 github.io 共享交互引擎
 * - 默认跟随系统 prefers-color-scheme + 手动切换记忆
 * - ZH / EN / DE 三语两段式无闪烁切换 + 胶囊滑块 / 窄屏下拉自适应（无回弹缓动）
 * - App 首页同款 CyberKeyBackdrop 呼吸三环 + Icons.Filled.VpnKey 往复流光渐变
 * - 胶囊分段滑块（使用界面预览 ↔ 最新更新日志，平滑无跳高切换）
 * - 双图上下遮罩滑入 + TagKnow 同款动态变色伸展进度条 + 触控滑动 + 方向键
 */
(function () {
  "use strict";

  const DATA = window.LACLAVE_DATA;
  const ASSETS_BASE = "./assets/";
  const SCREENS_BASE = ASSETS_BASE + "screens/";

  // 图标矢量：TOTP / Autofill / Import 1:1 复刻 App 原生矢量路径，尺寸统一 24x24
  const ICON_SVGS = {
    code: '<g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="16 18 22 12 16 6"></polyline><polyline points="8 6 2 12 8 18"></polyline><line x1="14" y1="4" x2="10" y2="20"></line></g>',
    shield: '<g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"></path><path d="m9 12 2 2 4-4"></path></g>',
    lock: '<g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="11" width="18" height="11" rx="2"></rect><path d="M7 11V7a5 5 0 0 1 10 0v4"></path><circle cx="12" cy="16.5" r="1.2" fill="currentColor" stroke="none"></circle></g>',
    // Material Icons.Rounded.Password（SettingsScreen.kt 系统自动填充服务同款）
    autofill:
      '<g fill="currentColor">' +
      '<rect x="2" y="17" width="20" height="2" rx="1"/>' +
      '<path d="M4.6 14.3L5.6 12.6L7.3 13.6L8 12.4L6.3 11.4L8 10.4L7.3 9.2L5.6 10.2L4.6 8.5L3.4 9.2L4.4 10.9L2.7 11.9L3.4 13.1L5.1 12.1L4.1 13.8Z" transform="translate(-0.3 -1.2)"/>' +
      '<path d="M11.4 14.3L12.4 12.6L14.1 13.6L14.8 12.4L13.1 11.4L14.8 10.4L14.1 9.2L12.4 10.2L11.4 8.5L10.2 9.2L11.2 10.9L9.5 11.9L10.2 13.1L11.9 12.1L10.9 13.8Z" transform="translate(-0.1 -1.2)"/>' +
      '<path d="M18.2 14.3L19.2 12.6L20.9 13.6L21.6 12.4L19.9 11.4L21.6 10.4L20.9 9.2L19.2 10.2L18.2 8.5L17 9.2L18 10.9L16.3 11.9L17 13.1L18.7 12.1L17.7 13.8Z" transform="translate(0.1 -1.2)"/>' +
      '</g>',
    // App TotpBadgeIcon.kt 1:1 TO/TP 正方形矢量
    totp:
      '<g fill="currentColor" fill-rule="evenodd">' +
      '<path d="M2 2H10.5V4.35H7.45V10.8H5.05V4.35H2Z"/>' +
      '<path d="M17 1.85C19.95 1.85 22 3.72 22 6.4C22 9.08 19.95 10.95 17 10.95C14.05 10.95 12 9.08 12 6.4C12 3.72 14.05 1.85 17 1.85ZM17 4.05C15.48 4.05 14.45 5 14.45 6.4C14.45 7.8 15.48 8.75 17 8.75C18.52 8.75 19.55 7.8 19.55 6.4C19.55 5 18.52 4.05 17 4.05Z"/>' +
      '<path d="M2 13.2H10.5V15.55H7.45V22H5.05V15.55H2Z"/>' +
      '<path d="M12.6 13.2H17.75C20.15 13.2 21.7 14.42 21.7 16.4C21.7 18.38 20.15 19.6 17.75 19.6H15.05V22H12.6ZM15.05 15.32V17.48H17.55C18.6 17.48 19.22 17.06 19.22 16.4C19.22 15.74 18.6 15.32 17.55 15.32Z"/>' +
      '</g>',
    sparkle: '<g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.4 6.6L21 12l-6.6 2.4L12 21l-2.4-6.6L3 12l6.6-2.4L12 3z"></path></g>',
    // 导入导出专属矢量：保留上方三来源方块与底托线，中间改为各取一半的隔开双向箭头
    import:
      '<g fill="currentColor">' +
      '<rect x="2" y="1.9" width="5.6" height="5.2" rx="1.5"/>' +
      '<rect x="9.2" y="1.9" width="5.6" height="5.2" rx="1.5"/>' +
      '<rect x="16.4" y="1.9" width="5.6" height="5.2" rx="1.5"/>' +
      '<path d="M9.6 9.1H10.1Q10.8 9.1 10.8 9.8V18.0Q10.8 18.8 10.0 18.8Q9.6 18.8 9.25 18.45L6.55 15.75Q6.0 15.2 6.55 14.65Q7.1 14.1 7.65 14.65L8.95 15.95V9.8Q8.95 9.1 9.6 9.1Z"/>' +
      '<path d="M14.4 18.8H13.9Q13.2 18.8 13.2 18.1V9.9Q13.2 9.1 14.0 9.1Q14.4 9.1 14.75 9.45L17.45 12.15Q18.0 12.7 17.45 13.25Q16.9 13.8 16.35 13.25L15.05 11.95V18.1Q15.05 18.8 14.4 18.8Z"/>' +
      '<rect x="5.5" y="20.4" width="13" height="1.9" rx="0.95"/>' +
      '</g>',
    globe: '<g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"></circle><ellipse cx="12" cy="12" rx="4" ry="9"></ellipse><line x1="3" y1="12" x2="21" y2="12"></line></g>',
  };

  function getSavedLang() {
    try {
      const saved = localStorage.getItem("laclave_lang");
      if (saved && DATA.i18n[saved]) return saved;
    } catch (e) {}
    const nav = (navigator.language || "zh").toLowerCase();
    if (nav.startsWith("de")) return "de";
    if (nav.startsWith("en")) return "en";
    return "zh";
  }

  function getCurrentTheme() {
    return document.documentElement.getAttribute("data-theme") || "light";
  }

  // =========================================================================
  // 1. CyberKeyBackdrop 同款呼吸三环 + VpnKey 往复流光渐变
  // =========================================================================
  function initBlobCanvas(canvas) {
    if (!canvas) return { fadeOut: () => {}, replay: () => {} };
    const ctx = canvas.getContext("2d");
    const reduced = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const xs = new Float32Array(12);
    const ys = new Float32Array(12);
    const keyGrad = document.getElementById("laClaveKeyGrad");
    const keyStops = keyGrad ? keyGrad.querySelectorAll("stop") : [];
    const keySvg = document.getElementById("cyber-key-svg");
    const blobAura = document.querySelector(".blob-aura");
    const heroVisual = canvas.closest(".hero-visual");
    let startTime = performance.now();
    let revealStart = performance.now();
    let isReplaying = !reduced;
    let isBlobInView = true;
    let rafId = null;

    // 仅在 ResizeObserver 触发时更新画布尺寸与中心柔光缓存，杜绝每帧 getBoundingClientRect() 与 createRadialGradient() 开销
    let cachedW = 0;
    let cachedH = 0;
    let cachedDpr = 1;
    let cachedGlowGrad = null;
    let cachedGlowTheme = null;

    // 桌面端鼠标微视差目标与平滑插值状态（触控设备自动关闭）
    const enableParallax =
      !reduced &&
      window.matchMedia &&
      window.matchMedia("(hover: hover) and (pointer: fine)").matches;
    let pxTarget = 0;
    let pyTarget = 0;
    let pxCur = 0;
    let pyCur = 0;
    if (enableParallax) {
      document.addEventListener(
        "mousemove",
        (e) => {
          const vw = window.innerWidth || 1;
          const vh = window.innerHeight || 1;
          pxTarget = Math.max(-1, Math.min(1, (e.clientX / vw - 0.5) * 2));
          pyTarget = Math.max(-1, Math.min(1, (e.clientY / vh - 0.5) * 2));
        },
        { passive: true }
      );
      document.addEventListener("mouseleave", () => {
        pxTarget = 0;
        pyTarget = 0;
      });
    }

    function rebuildGlowCache(isDark) {
      if (cachedW <= 0 || cachedH <= 0) return;
      const cx = cachedW * 0.5;
      const cy = cachedH * 0.5;
      const unit = Math.min(cachedW, cachedH) / 420;
      const baseGlow = isDark ? "rgba(148, 146, 245, 0.16)" : "rgba(175, 82, 222, 0.16)";
      const rg = ctx.createRadialGradient(cx, cy, 8 * unit, cx, cy, 96 * unit);
      rg.addColorStop(0, baseGlow);
      rg.addColorStop(1, "rgba(0,0,0,0)");
      cachedGlowGrad = rg;
      cachedGlowTheme = isDark;
    }

    function syncCanvasSize(rect) {
      const w = rect ? rect.width : canvas.clientWidth;
      const h = rect ? rect.height : canvas.clientHeight;
      if (w <= 0 || h <= 0) return;
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const targetW = Math.max(1, Math.round(w * dpr));
      const targetH = Math.max(1, Math.round(h * dpr));
      if (canvas.width !== targetW || canvas.height !== targetH || cachedW !== w || cachedH !== h || cachedDpr !== dpr) {
        cachedW = w;
        cachedH = h;
        cachedDpr = dpr;
        canvas.width = targetW;
        canvas.height = targetH;
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
        cachedGlowGrad = null;
      }
    }

    function startLoop() {
      if (reduced || rafId || document.hidden || !isBlobInView) return;
      rafId = requestAnimationFrame(frame);
    }

    function stopLoop() {
      if (rafId) {
        cancelAnimationFrame(rafId);
        rafId = null;
      }
    }

    function easeOutCubic(v) {
      const c = Math.max(0, Math.min(1, v));
      return 1 - Math.pow(1 - c, 3);
    }

    function segAlpha(elapsed, start, dur) {
      if (reduced) return 1;
      return easeOutCubic((elapsed - start) / dur);
    }

    // 严格复用 HomeSearchScreen.kt drawOrganicBlob 变形公式
    function drawOrganicBlob(cx, cy, baseR, phase, amp, color, lineW, dash) {
      const n = 12;
      const step = (Math.PI * 2) / n;
      for (let i = 0; i < n; i++) {
        const a = i * step;
        const deform = Math.sin(a * 2 + phase) * 0.6 + Math.cos(a * 3 - phase * 2) * 0.4;
        const r = baseR * (1 + amp * deform);
        xs[i] = cx + Math.cos(a) * r;
        ys[i] = cy + Math.sin(a) * r;
      }
      ctx.beginPath();
      ctx.moveTo((xs[n - 1] + xs[0]) * 0.5, (ys[n - 1] + ys[0]) * 0.5);
      for (let i = 0; i < n; i++) {
        const next = (i + 1) % n;
        ctx.quadraticCurveTo(xs[i], ys[i], (xs[i] + xs[next]) * 0.5, (ys[i] + ys[next]) * 0.5);
      }
      ctx.closePath();
      ctx.strokeStyle = color;
      ctx.lineWidth = lineW;
      ctx.lineCap = "round";
      ctx.setLineDash(dash);
      ctx.stroke();
      ctx.setLineDash([]);
    }

    function updateKeyShimmer(elapsedSec, isDark) {
      if (!keyGrad || keyStops.length < 4) return;
      const colors = isDark
        ? [
            { c: "#FF6E66", o: "0.72" },
            { c: "#C884F0", o: "0.74" },
            { c: "#6FD0F7", o: "0.74" },
            { c: "#FF6E66", o: "0.72" },
          ]
        : [
            { c: "#FF3B30", o: "0.62" },
            { c: "#AF52DE", o: "0.66" },
            { c: "#5AC8FA", o: "0.68" },
            { c: "#FF3B30", o: "0.62" },
          ];
      for (let i = 0; i < 4; i++) {
        keyStops[i].setAttribute("stop-color", colors[i].c);
        keyStops[i].setAttribute("stop-opacity", colors[i].o);
      }
      // 6s 往复 sweepCycle（对齐 HomeSearchScreen.kt:848-853）
      const sweepCycle = (elapsedSec % 6) / 3;
      const sweepFraction = sweepCycle <= 1 ? sweepCycle : 2 - sweepCycle;
      const size = 24;
      const startX = -size * 0.5 + sweepFraction * size * 1.4;
      keyGrad.setAttribute("x1", startX.toFixed(2));
      keyGrad.setAttribute("y1", "0");
      keyGrad.setAttribute("x2", (startX + size * 1.2).toFixed(2));
      keyGrad.setAttribute("y2", String(size));
      if (keySvg) {
        keySvg.style.filter = isDark
          ? "drop-shadow(0 12px 26px rgba(148, 146, 245, 0.24))"
          : "drop-shadow(0 10px 22px rgba(175, 82, 222, 0.20))";
      }
    }

    function frame(now) {
      rafId = null;
      if (cachedW <= 0 || cachedH <= 0) {
        syncCanvasSize();
      }
      const w = cachedW;
      const h = cachedH;
      if (w <= 0 || h <= 0) {
        startLoop();
        return;
      }

      const isDark = getCurrentTheme() === "dark" || canvas.dataset.forceDark === "true";
      if (!cachedGlowGrad || cachedGlowTheme !== isDark) {
        rebuildGlowCache(isDark);
      }

      const t = reduced ? 0 : (now - startTime) / 1000;
      const revT = reduced ? 99 : (now - revealStart) / 1000;
      const aKey = segAlpha(revT, 0.0, 0.36);
      const aGlow = segAlpha(revT, 0.04, 0.42);
      const aR1 = segAlpha(revT, 0.16, 0.40);
      const aR2 = segAlpha(revT, 0.32, 0.40);
      const aR3 = segAlpha(revT, 0.48, 0.42);
      if (isReplaying && revT >= 0.96) isReplaying = false;

      const cx = w * 0.5;
      const cy = h * 0.5;
      // 分母 420 预留变形振幅与描边余量，确保最外圈任何旋转相位均不触边裁切
      const unit = Math.min(w, h) / 420;

      // 鼠标微视差平滑跟随（钥匙正向 ±6px，三环反向递增微移营造景深）
      if (enableParallax) {
        pxCur += (pxTarget - pxCur) * 0.08;
        pyCur += (pyTarget - pyCur) * 0.08;
      }

      ctx.clearRect(0, 0, w, h);

      const spin1 = ((t % 15) / 15) * Math.PI * 2;
      const spin2 = -((t % 20) / 20) * Math.PI * 2;
      const spin3 = ((t % 25) / 25) * Math.PI * 2;
      const morph = ((t % 9) / 9) * Math.PI * 2;

      const c1 = isDark ? `rgba(245, 206, 66, ${(0.40 * aR1).toFixed(3)})` : `rgba(255, 204, 0, ${(0.55 * aR1).toFixed(3)})`;
      const c2 = isDark ? `rgba(100, 174, 255, ${(0.32 * aR2).toFixed(3)})` : `rgba(0, 122, 255, ${(0.42 * aR2).toFixed(3)})`;
      const c3 = isDark ? `rgba(200, 132, 240, ${(0.32 * aR3).toFixed(3)})` : `rgba(175, 82, 222, ${(0.42 * aR3).toFixed(3)})`;

      // Ring 1 (dashed inner)
      if (aR1 > 0.005) {
        ctx.save();
        ctx.translate(cx - pxCur * 1.6, cy - pyCur * 1.6);
        ctx.rotate(spin1);
        ctx.scale(0.94 + 0.06 * aR1, 0.94 + 0.06 * aR1);
        ctx.translate(-cx, -cy);
        drawOrganicBlob(cx, cy, 105 * unit, morph, 0.055, c1, Math.max(2, 3 * unit), [14 * unit, 10 * unit]);
        ctx.restore();
      }

      // Ring 2 (solid mid)
      if (aR2 > 0.005) {
        ctx.save();
        ctx.translate(cx - pxCur * 2.8, cy - pyCur * 2.8);
        ctx.rotate(spin2);
        ctx.scale(0.94 + 0.06 * aR2, 0.94 + 0.06 * aR2);
        ctx.translate(-cx, -cy);
        drawOrganicBlob(cx, cy, 140 * unit, morph + 1.4, 0.045, c2, Math.max(1.5, 2 * unit), []);
        ctx.restore();
      }

      // Ring 3 (dotted outer)
      if (aR3 > 0.005) {
        ctx.save();
        ctx.translate(cx - pxCur * 4.0, cy - pyCur * 4.0);
        ctx.rotate(spin3);
        ctx.scale(0.95 + 0.05 * aR3, 0.95 + 0.05 * aR3);
        ctx.translate(-cx, -cy);
        drawOrganicBlob(cx, cy, 174 * unit, morph + 2.8, 0.04, c3, Math.max(2, 3 * unit), [1.5 * unit, 11 * unit]);
        ctx.restore();
      }

      // Center radial glow（复用缓存梯度对象，仅调 alpha）
      if (aGlow > 0.005 && cachedGlowGrad) {
        ctx.save();
        ctx.globalAlpha = aGlow;
        ctx.fillStyle = cachedGlowGrad;
        ctx.beginPath();
        ctx.arc(cx, cy, 96 * unit, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }

      if (keySvg) {
        keySvg.style.opacity = aKey.toFixed(3);
        const kx = (pxCur * 6).toFixed(2);
        const ky = (pyCur * 6).toFixed(2);
        const ks = (0.88 + 0.12 * aKey).toFixed(3);
        keySvg.style.transform = `translate3d(${kx}px, ${ky}px, 0) scale(${ks})`;
      }

      updateKeyShimmer(t, isDark);

      startLoop();
    }

    syncCanvasSize();
    if (window.ResizeObserver) {
      const ro = new ResizeObserver((entries) => {
        if (entries[0]) syncCanvasSize(entries[0].contentRect);
        if (reduced) frame(performance.now());
      });
      ro.observe(canvas);
    } else {
      window.addEventListener("resize", () => {
        syncCanvasSize();
        if (reduced) frame(performance.now());
      });
    }

    // 滚出视口时彻底停帧，避免后台无效消耗 GPU/电量
    if (window.IntersectionObserver && heroVisual) {
      const io = new IntersectionObserver(
        (entries) => {
          isBlobInView = entries[0].isIntersecting;
          if (isBlobInView) {
            startLoop();
          } else {
            stopLoop();
          }
        },
        { threshold: 0.01 }
      );
      io.observe(heroVisual);
    }

    if (reduced) {
      frame(performance.now());
    } else {
      startLoop();
    }

    document.addEventListener("visibilitychange", () => {
      if (document.hidden) {
        stopLoop();
      } else {
        startLoop();
      }
    });

    return {
      fadeOut() {
        if (heroVisual) heroVisual.classList.add("blob-lang-out");
        if (blobAura) blobAura.classList.add("aura-lang-out");
      },
      replay() {
        if (heroVisual) heroVisual.classList.remove("blob-lang-out");
        if (blobAura) blobAura.classList.remove("aura-lang-out");
        revealStart = performance.now();
        isReplaying = !reduced;
        if (reduced) {
          frame(performance.now());
        } else {
          startLoop();
        }
      },
    };
  }

  // =========================================================================
  // 2. 初始化主题 / 语言 / 滑块 / 轮播
  // =========================================================================
  document.addEventListener("DOMContentLoaded", () => {
    let currentLang = getSavedLang();
    let currentTab = "preview"; // "preview" | "changelog"
    let currentSlide = 0;
    let isSwitchingLang = false;

    const blobCanvas = document.getElementById("cyber-blob-canvas");
    const blobController = initBlobCanvas(blobCanvas);

    // 预加载相邻（上一张/下一张）截图，避免点击切页特别是双图进场时出现加载闪烁
    const preloadedScreens = new Set();
    function preloadScreenFile(file) {
      if (!file || preloadedScreens.has(file)) return;
      preloadedScreens.add(file);
      const img = new Image();
      img.decoding = "async";
      img.src = SCREENS_BASE + file;
      if (img.decode) {
        img.decode().catch(() => {});
      }
    }
    function preloadAdjacentSlides(idx) {
      const len = DATA.slides.length;
      const neighbors = [(idx - 1 + len) % len, (idx + 1) % len, idx];
      neighbors.forEach((ni) => {
        const s = DATA.slides[ni];
        if (!s) return;
        if (s.mode === "single") {
          preloadScreenFile(s.screen);
        } else {
          preloadScreenFile(s.left);
          preloadScreenFile(s.right);
        }
      });
    }

    // 600px → 480px 连续平滑过渡头部柔化底罩，压制条纹干扰
    const heroScrim = document.getElementById("hero-quiet-scrim");
    function updateHeroScrim() {
      if (!heroScrim) return;
      const vw = window.innerWidth;
      const t = Math.max(0, Math.min(1, (600 - vw) / 120));
      heroScrim.style.setProperty("--scrim-factor", t.toFixed(3));
    }

    // 检测 Kotlin + Jetpack Compose 是否折行：固定未收缩基准宽 + flex-basis: 100% 强制换行，彻底消除临界粘连
    const metaEl = document.getElementById("hero-meta");
    const metaP1 = document.getElementById("meta-part-1");
    const metaDot = metaEl ? metaEl.querySelector(".meta-dot") : null;
    const metaP2 = document.getElementById("meta-part-2");
    let dotNaturalWidth = 22;
    function checkMetaWrap() {
      if (!metaEl || !metaP1 || !metaP2) return;
      if (metaDot && !metaEl.classList.contains("is-wrapped")) {
        const mw = metaDot.getBoundingClientRect().width;
        if (mw > 4) dotNaturalWidth = mw + 14;
      }
      const needed = metaP1.offsetWidth + dotNaturalWidth + metaP2.offsetWidth;
      const available = metaEl.clientWidth;
      const shouldWrap = needed > available - 1;
      metaEl.classList.toggle("is-wrapped", shouldWrap);
    }

    // 仅对当前视口 ±30% 缓冲带内的区块执行瀑布流错峰入场，降低视觉等待时间
    function getViewportCascadeTargets() {
      const all = Array.from(document.querySelectorAll(".cascade-item"));
      const vh = window.innerHeight || 800;
      const minTop = -vh * 0.30;
      const maxBot = vh * 1.30;
      const inView = [];
      const outView = [];
      all.forEach((el) => {
        const r = el.getBoundingClientRect();
        if (r.bottom >= minTop && r.top <= maxBot) {
          inView.push(el);
        } else {
          outView.push(el);
        }
      });
      return { inView, outView };
    }

    function playViewportCascade(inView, outView) {
      outView.forEach((el) => {
        el.classList.remove("cascade-fading");
        el.style.animation = "";
        el.style.animationDelay = "";
        el.style.opacity = "";
      });
      inView.forEach((el, idx) => {
        el.classList.remove("cascade-fading");
        el.classList.add("is-animating");
        el.style.animation = "none";
        el.style.opacity = "0";
        void el.offsetWidth;
        el.style.animation = "cascadeReveal 0.58s var(--ease-panel) both";
        el.style.animationDelay = `${idx * 48}ms`;
        el.style.opacity = "";
        el.addEventListener(
          "animationend",
          () => el.classList.remove("is-animating"),
          { once: true }
        );
      });
    }

    const themeBtn = document.getElementById("btn-theme");
    let themeTimer = null;
    function setTheme(theme) {
      document.documentElement.classList.add("theme-transitioning");
      if (themeTimer) clearTimeout(themeTimer);
      requestAnimationFrame(() => {
        document.documentElement.setAttribute("data-theme", theme);
      });
      try {
        localStorage.setItem("laclave_theme", theme);
      } catch (e) {}
      themeTimer = setTimeout(() => {
        document.documentElement.classList.remove("theme-transitioning");
        themeTimer = null;
      }, 520);
    }
    if (themeBtn) {
      themeBtn.addEventListener("click", () => {
        const next = getCurrentTheme() === "dark" ? "light" : "dark";
        setTheme(next);
      });
    }
    if (window.matchMedia) {
      const mq = window.matchMedia("(prefers-color-scheme: dark)");
      const onChange = (e) => {
        try {
          if (localStorage.getItem("laclave_theme")) return;
        } catch (err) {}
        document.documentElement.setAttribute("data-theme", e.matches ? "dark" : "light");
      };
      if (mq.addEventListener) mq.addEventListener("change", onChange);
    }

    function renderFeatures(dict) {
      const grid = document.getElementById("features-grid");
      if (!grid) return;
      grid.innerHTML = dict.features
        .map((f) => {
          const descHtml = (f.descLines || [f.desc || ""])
            .map((line) => `<span class="feature-desc-line">${line}</span>`)
            .join("");
          return `
        <article class="feature-card">
          <div class="feature-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="20" height="20">${ICON_SVGS[f.icon] || ""}</svg>
          </div>
          <div class="feature-text">
            <h3>${f.title}</h3>
            <p>${descHtml}</p>
          </div>
        </article>`;
        })
        .join("");
    }

    function renderChangelog(dict, animate = false) {
      const el = document.getElementById("changelog-list");
      if (!el) return;
      el.innerHTML = dict.changelogItems
        .map(
          (item, i) => `
        <li class="cl-item${animate ? " cl-waterfall" : ""}" style="--i:${Math.min(i, 12)}">
          <span class="cl-tag ${item.cls}">${item.tag}</span>
          <span class="cl-text">${item.text}</span>
        </li>`
        )
        .join("");
    }

    // TagKnow 同款动态进度指示条 + 智能自动轮播进度填充（GPU scaleX，零重排）
    const dotsWrap = document.getElementById("carousel-dots");
    const showcaseCard = document.querySelector(".showcase-card");
    const reducedMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    let isPreviewInView = false;
    let isAutoPausedByHover = false;
    let autoDwellTimer = null;
    let autoAdvanceTimer = null;
    let autoResumeTimer = null;
    let autoEnabledAfterEnter = false;

    function getSlideDuration(idx) {
      return DATA.slides[idx].mode === "dual" ? 6500 : 5000;
    }

    function clearAutoTimers() {
      if (autoAdvanceTimer) {
        clearTimeout(autoAdvanceTimer);
        autoAdvanceTimer = null;
      }
      if (dotsWrap) {
        dotsWrap.querySelectorAll(".dot-fill").forEach((f) => {
          f.style.transition = "none";
          f.style.transform = "scaleX(0)";
        });
      }
    }

    function scheduleAutoAdvance() {
      clearAutoTimers();
      if (
        reducedMotion ||
        !isPreviewInView ||
        !autoEnabledAfterEnter ||
        isAutoPausedByHover ||
        autoResumeTimer ||
        currentTab !== "preview" ||
        document.hidden
      ) {
        return;
      }
      const dur = getSlideDuration(currentSlide);
      const activeDot = dotsWrap ? dotsWrap.querySelector(".carousel-dot.active .dot-fill") : null;
      if (activeDot) {
        activeDot.style.transition = "none";
        activeDot.style.transform = "scaleX(0)";
        void activeDot.offsetWidth;
        activeDot.style.transition = `transform ${dur}ms linear`;
        activeDot.style.transform = "scaleX(1)";
      }
      autoAdvanceTimer = setTimeout(() => {
        autoAdvanceTimer = null;
        if (currentTab === "preview" && isPreviewInView && !document.hidden && !isAutoPausedByHover) {
          goToSlide(currentSlide + 1, true);
        }
      }, dur);
    }

    function pauseForUserTakeover() {
      clearAutoTimers();
      if (autoResumeTimer) clearTimeout(autoResumeTimer);
      autoResumeTimer = setTimeout(() => {
        autoResumeTimer = null;
        scheduleAutoAdvance();
      }, 6000);
    }

    function initDots() {
      if (!dotsWrap) return;
      dotsWrap.innerHTML = DATA.slides
        .map(
          (s, i) =>
            `<button class="carousel-dot" data-idx="${i}" aria-label="${s.num}"><span class="dot-fill" aria-hidden="true"></span></button>`
        )
        .join("");
      dotsWrap.querySelectorAll(".carousel-dot").forEach((btn) => {
        btn.addEventListener("click", () => {
          goToSlide(parseInt(btn.dataset.idx, 10), false);
        });
      });
      syncDots();
    }

    function syncDots() {
      if (!dotsWrap) return;
      const accent = DATA.slides[currentSlide].accent;
      dotsWrap.querySelectorAll(".carousel-dot").forEach((btn, i) => {
        const isActive = i === currentSlide;
        btn.classList.toggle("active", isActive);
        btn.style.backgroundColor = isActive ? accent + "40" : "";
        const fill = btn.querySelector(".dot-fill");
        if (fill) {
          fill.style.backgroundColor = isActive ? accent : "transparent";
          if (!isActive) {
            fill.style.transition = "none";
            fill.style.transform = "scaleX(0)";
          }
        }
      });
    }

    // 钛金属拟真手机外框渲染（对齐小红书 xhs_core.py 风格，无矩形底板背景）
    function buildPhoneHTML(screenFile, caption, extraCls, floatCapCls) {
      const capHtml = floatCapCls
        ? `<figcaption class="phone-float-cap ${floatCapCls}">${caption}</figcaption>`
        : "";
      return `
        <figure class="phone-frame ${extraCls || ""}">
          <span class="phone-btn-vol-up" aria-hidden="true"></span>
          <span class="phone-btn-vol-dn" aria-hidden="true"></span>
          <span class="phone-btn-pwr" aria-hidden="true"></span>
          <div class="phone-screen-wrap">
            <div class="phone-notch" aria-hidden="true"></div>
            <img src="${SCREENS_BASE + screenFile}" width="720" height="1600" alt="${caption}" decoding="async" draggable="false" />
            <div class="phone-glare" aria-hidden="true"></div>
          </div>
          ${capHtml}
        </figure>`;
    }

    const stageEl = document.getElementById("preview-stage");
    let slideTimer = null;

    function buildSlideMarkup(slideMeta, slideText, dir) {
      const enterClass = dir === "prev" ? "enter-from-left" : "enter-from-right";
      const descHtml = (slideText.descLines || [slideText.desc || ""])
        .map((line) => `<span class="slide-desc-line">${line}</span>`)
        .join("");

      if (slideMeta.mode === "single") {
        return `
        <div class="slide-content mode-single ${enterClass}">
          <div class="slide-meta">
            <div class="slide-num-row">
              <span class="slide-num" style="color:${slideMeta.accent}">${slideMeta.num} / ${String(DATA.slides.length).padStart(2, "0")}</span>
              <span class="slide-en-tag">${slideText.tag}</span>
            </div>
            <h3 class="slide-title">${slideText.title}</h3>
            <p class="slide-desc">${descHtml}</p>
            <div class="slide-cap-pair">
              <span class="slide-cap-chip">${slideText.cap}</span>
            </div>
          </div>
          <div class="slide-phones single-wrap">
            ${buildPhoneHTML(slideMeta.screen, slideText.cap, "phone-single-in", "")}
          </div>
        </div>`;
      }

      const rightBezelClass = slideMeta.rightLightBezel ? "phone-light-bezel" : "";
      return `
        <div class="slide-content mode-dual ${enterClass}">
          <div class="slide-meta">
            <div class="slide-num-row">
              <span class="slide-num" style="color:${slideMeta.accent}">${slideMeta.num} / ${String(DATA.slides.length).padStart(2, "0")}</span>
              <span class="slide-en-tag">${slideText.tag}</span>
            </div>
            <h3 class="slide-title">${slideText.title}</h3>
            <p class="slide-desc">${descHtml}</p>
            <div class="slide-cap-pair">
              <span class="slide-cap-chip">${slideText.capL}</span>
              <span class="slide-cap-chip">${slideText.capR}</span>
            </div>
          </div>
          <div class="slide-phones dual-wrap">
            <div class="dual-mask-slot slot-left">
              ${buildPhoneHTML(slideMeta.left, slideText.capL, "phone-left-in", "cap-top")}
            </div>
            <div class="dual-mask-slot slot-right">
              ${buildPhoneHTML(slideMeta.right, slideText.capR, "phone-right-in " + rightBezelClass, "cap-bottom")}
            </div>
          </div>
        </div>`;
    }

    // 智能定高：在同宽隐形探针中实测当前语言与视口下 8 页的最大真实高度，锁定统一高度（零溢出 + 按钮绝对不跳动）
    let stageHeightTimer = null;
    function syncPreviewStageHeight() {
      if (!stageEl) return;
      const isDesktop = window.innerWidth > 980;
      if (isDesktop) {
        stageEl.style.height = "540px";
        return;
      }
      const w = stageEl.clientWidth;
      if (w <= 0) return;

      const probe = document.createElement("div");
      probe.setAttribute("aria-hidden", "true");
      probe.style.cssText =
        `position:absolute;left:-9999px;top:0;visibility:hidden;pointer-events:none;width:${w}px;`;
      document.body.appendChild(probe);

      const dict = DATA.i18n[currentLang];
      let maxH = 0;
      for (let i = 0; i < DATA.slides.length; i++) {
        probe.innerHTML = buildSlideMarkup(DATA.slides[i], dict.slides[i], "next");
        const sc = probe.querySelector(".slide-content");
        if (sc) {
          sc.classList.add("is-active");
          sc.style.height = "auto";
          sc.style.opacity = "1";
          sc.style.transform = "none";
          const h = sc.getBoundingClientRect().height;
          if (h > maxH) maxH = h;
        }
      }
      document.body.removeChild(probe);

      if (maxH > 0) {
        stageEl.style.height = Math.ceil(maxH + 24) + "px";
      }
    }

    function ensureCurrentSlideFits() {
      if (!stageEl || window.innerWidth > 980) return;
      const cur = stageEl.querySelector(".slide-content");
      if (!cur) return;
      const prevH = cur.style.height;
      cur.style.height = "auto";
      const realH = Math.ceil(cur.getBoundingClientRect().height + 24);
      cur.style.height = prevH;
      const curStageH = parseFloat(stageEl.style.height) || 0;
      if (realH > curStageH) {
        stageEl.style.height = realH + "px";
      }
    }

    function scheduleSyncStageHeight() {
      if (stageHeightTimer) clearTimeout(stageHeightTimer);
      stageHeightTimer = setTimeout(syncPreviewStageHeight, 80);
    }

    function renderSlide(dir, animate = true) {
      if (!stageEl) return;
      const dict = DATA.i18n[currentLang];
      const meta = DATA.slides[currentSlide];
      const text = dict.slides[currentSlide];

      if (!animate) {
        stageEl.innerHTML = buildSlideMarkup(meta, text, dir);
        const cur = stageEl.querySelector(".slide-content");
        if (cur) cur.classList.add("is-active");
        syncDots();
        preloadAdjacentSlides(currentSlide);
        requestAnimationFrame(ensureCurrentSlideFits);
        return;
      }

      if (slideTimer) clearTimeout(slideTimer);
      const old = stageEl.querySelector(".slide-content");
      const isNarrow = window.matchMedia && window.matchMedia("(max-width: 640px)").matches;
      const oldIsDual = old && old.classList.contains("mode-dual");
      const nextIsDual = meta.mode === "dual";

      if (old) {
        old.classList.remove("is-active");
        // 窄屏下：双→双 分别向左右淡出；双→单 或 单→任意 按点击方向整体出场
        if (isNarrow && oldIsDual && nextIsDual) {
          old.classList.add("exit-dual-split");
        } else {
          old.classList.add(dir === "prev" ? "exit-to-right" : "exit-to-left");
        }
      }

      syncDots();
      preloadAdjacentSlides(currentSlide);
      slideTimer = setTimeout(() => {
        stageEl.innerHTML = buildSlideMarkup(meta, text, dir);
        const cur = stageEl.querySelector(".slide-content");
        if (cur) {
          void cur.offsetWidth;
          requestAnimationFrame(() => {
            cur.classList.add("is-active");
            ensureCurrentSlideFits();
          });
        }
      }, old ? 220 : 0);
    }

    function goToSlide(nextIdx, fromAuto = false) {
      const len = DATA.slides.length;
      const normalized = ((nextIdx % len) + len) % len;
      if (normalized === currentSlide) return;
      const dir = fromAuto ? "next" : (normalized > currentSlide ? "next" : "prev");
      currentSlide = normalized;
      renderSlide(dir, true);
      if (fromAuto) {
        scheduleAutoAdvance();
      } else {
        pauseForUserTakeover();
      }
    }

    const btnPrev = document.getElementById("btn-slide-prev");
    const btnNext = document.getElementById("btn-slide-next");
    if (btnPrev) btnPrev.addEventListener("click", () => goToSlide(currentSlide - 1, false));
    if (btnNext) btnNext.addEventListener("click", () => goToSlide(currentSlide + 1, false));

    if (stageEl) {
      let txStart = 0;
      let tyStart = 0;
      stageEl.addEventListener(
        "touchstart",
        (e) => {
          txStart = e.changedTouches[0].clientX;
          tyStart = e.changedTouches[0].clientY;
        },
        { passive: true }
      );
      stageEl.addEventListener(
        "touchend",
        (e) => {
          const dx = e.changedTouches[0].clientX - txStart;
          const dy = e.changedTouches[0].clientY - tyStart;
          if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.4) {
            goToSlide(currentSlide + (dx < 0 ? 1 : -1));
          }
        },
        { passive: true }
      );
    }

    document.addEventListener("keydown", (e) => {
      if (currentTab !== "preview") return;
      if (e.key === "ArrowLeft") goToSlide(currentSlide - 1);
      if (e.key === "ArrowRight") goToSlide(currentSlide + 1);
    });

    function positionPill(container, activeBtn, pill) {
      if (!container || !activeBtn || !pill) return;
      const cRect = container.getBoundingClientRect();
      const bRect = activeBtn.getBoundingClientRect();
      if (bRect.width === 0) return;
      pill.style.left = (bRect.left - cRect.left) + "px";
      pill.style.width = bRect.width + "px";
    }

    // 主视图分段滑块（使用界面预览 ↔ 最新更新日志，优雅非线性交叉淡入）
    const viewSwitch = document.getElementById("view-switch");
    const viewPill = document.getElementById("view-switch-pill");
    const tabPreviewPanel = document.getElementById("panel-preview");
    const tabChangelogPanel = document.getElementById("panel-changelog");

    function setTab(tab) {
      currentTab = tab;
      document.querySelectorAll(".seg-tab-btn").forEach((btn) => {
        const isActive = btn.dataset.tab === tab;
        btn.classList.toggle("active", isActive);
        btn.setAttribute("aria-selected", String(isActive));
        if (isActive) positionPill(viewSwitch, btn, viewPill);
      });
      if (tabPreviewPanel && tabChangelogPanel) {
        const showPreview = tab === "preview";
        tabPreviewPanel.classList.toggle("active", showPreview);
        tabPreviewPanel.setAttribute("aria-hidden", String(!showPreview));
        tabChangelogPanel.classList.toggle("active", !showPreview);
        tabChangelogPanel.setAttribute("aria-hidden", String(showPreview));
        if (!showPreview) {
          clearAutoTimers();
          renderChangelog(DATA.i18n[currentLang], true);
        } else {
          scheduleAutoAdvance();
        }
      }
    }

    document.querySelectorAll(".seg-tab-btn").forEach((btn) => {
      btn.addEventListener("click", () => setTab(btn.dataset.tab));
    });

    const langSlider = document.getElementById("lang-slider");
    const langPill = document.getElementById("lang-pill");
    const langDropdown = document.getElementById("lang-dropdown");
    const langDropTrigger = document.getElementById("lang-dropdown-trigger");
    const langDropLabel = document.getElementById("lang-dropdown-label");
    const langLabels = { zh: "中文", en: "EN", de: "DE" };

    // 点击下载按钮后弹出项目同款上方 Toast（滑入 -> 停留 2s -> 原地平滑淡出）
    const toastEl = document.getElementById("download-toast");
    const toastL1 = document.getElementById("toast-line-1");
    const toastL2 = document.getElementById("toast-line-2");
    let toastHideTimer = null;
    function showDownloadToast() {
      if (!toastEl) return;
      const dict = DATA.i18n[currentLang];
      if (toastL1 && dict.defaultPinLine1) toastL1.textContent = dict.defaultPinLine1;
      if (toastL2 && dict.defaultPinLine2) toastL2.textContent = dict.defaultPinLine2;
      if (toastHideTimer) clearTimeout(toastHideTimer);
      toastEl.classList.remove("is-leaving");
      toastEl.classList.add("is-visible");
      toastHideTimer = setTimeout(() => {
        toastEl.classList.remove("is-visible");
        toastEl.classList.add("is-leaving");
        toastHideTimer = setTimeout(() => {
          toastEl.classList.remove("is-leaving");
          toastHideTimer = null;
        }, 360);
      }, 2000);
    }

    document.querySelectorAll('[data-link="apk"]').forEach((btn) => {
      btn.addEventListener("click", () => showDownloadToast());
    });

    function applyLang(lang, withFade) {
      const dict = DATA.i18n[lang];
      if (!dict) return;
      const runUpdate = () => {
        document.documentElement.lang = dict.htmlLang;
        document.title = dict.pageTitle;
        document.querySelectorAll("[data-i18n]").forEach((el) => {
          const key = el.getAttribute("data-i18n");
          if (dict[key] === undefined) return;
          if (key === "featuresSub" || key === "heroSub") {
            el.innerHTML = dict[key];
          } else {
            el.textContent = dict[key];
          }
        });
        const hlEl = document.getElementById("hero-headline");
        if (hlEl && dict.heroHeadlineLines) {
          hlEl.innerHTML = dict.heroHeadlineLines.join("<br />");
        }
        if (metaP1 && dict.metaPart1 !== undefined) metaP1.textContent = dict.metaPart1;
        if (metaP2 && dict.metaPart2 !== undefined) metaP2.textContent = dict.metaPart2;
        if (btnPrev) btnPrev.setAttribute("aria-label", dict.prevAria);
        if (btnNext) btnNext.setAttribute("aria-label", dict.nextAria);
        if (themeBtn) themeBtn.setAttribute("aria-label", dict.themeAria);
        if (toastL1 && dict.defaultPinLine1) toastL1.textContent = dict.defaultPinLine1;
        if (toastL2 && dict.defaultPinLine2) toastL2.textContent = dict.defaultPinLine2;
        if (dict.licenseUrl) {
          document.querySelectorAll('[data-link="license"]').forEach((a) => {
            a.setAttribute("href", dict.licenseUrl);
          });
        }
        renderFeatures(dict);
        renderChangelog(dict, false);
        renderSlide("next", false);

        document.querySelectorAll(".lang-btn").forEach((btn) => {
          const active = btn.dataset.lang === lang;
          btn.classList.toggle("active", active);
          if (active) positionPill(langSlider, btn, langPill);
        });
        if (langDropLabel) langDropLabel.textContent = langLabels[lang];
        document.querySelectorAll(".lang-drop-item").forEach((item) => {
          item.classList.toggle("active", item.dataset.lang === lang);
        });
        const activeTabBtn = document.querySelector(".seg-tab-btn.active");
        if (activeTabBtn) positionPill(viewSwitch, activeTabBtn, viewPill);
        requestAnimationFrame(() => {
          checkMetaWrap();
          syncPreviewStageHeight();
        });
      };

      if (!withFade) {
        runUpdate();
        return;
      }
      if (isSwitchingLang) return;
      isSwitchingLang = true;

      // 视口 ±30% 缓冲瀑布流 + Blob 同步快速淡出
      const { inView, outView } = getViewportCascadeTargets();
      blobController.fadeOut();
      inView.forEach((el) => {
        el.style.animation = "";
        el.classList.add("cascade-fading");
      });

      setTimeout(() => {
        currentLang = lang;
        try {
          localStorage.setItem("laclave_lang", lang);
        } catch (e) {}
        runUpdate();
        if (currentTab === "changelog") {
          renderChangelog(DATA.i18n[currentLang], true);
        }

        playViewportCascade(inView, outView);
        blobController.replay();

        setTimeout(() => {
          isSwitchingLang = false;
        }, 200);
      }, 185);
    }

    document.querySelectorAll(".lang-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const l = btn.dataset.lang;
        if (l !== currentLang) applyLang(l, true);
      });
    });

    if (langDropTrigger && langDropdown) {
      langDropTrigger.addEventListener("click", (e) => {
        e.stopPropagation();
        langDropdown.classList.toggle("open");
      });
      document.querySelectorAll(".lang-drop-item").forEach((item) => {
        item.addEventListener("click", () => {
          const l = item.dataset.lang;
          langDropdown.classList.remove("open");
          if (l !== currentLang) applyLang(l, true);
        });
      });
      document.addEventListener("click", () => langDropdown.classList.remove("open"));
    }

    document.querySelectorAll("[data-link]").forEach((a) => {
      const k = a.getAttribute("data-link");
      if (DATA.links[k]) a.setAttribute("href", DATA.links[k]);
    });

    // 智能进入视口判断：>= 65% 可视面积且停留 >= 600ms 才启动自动轮播
    if (window.IntersectionObserver && stageEl) {
      const previewIO = new IntersectionObserver(
        (entries) => {
          const entry = entries[0];
          const nowInView = entry.isIntersecting && entry.intersectionRatio >= 0.65;
          if (nowInView && !isPreviewInView) {
            isPreviewInView = true;
            if (autoDwellTimer) clearTimeout(autoDwellTimer);
            autoDwellTimer = setTimeout(() => {
              autoDwellTimer = null;
              if (isPreviewInView) {
                autoEnabledAfterEnter = true;
                scheduleAutoAdvance();
              }
            }, 600);
          } else if (!nowInView && isPreviewInView) {
            isPreviewInView = false;
            autoEnabledAfterEnter = false;
            if (autoDwellTimer) {
              clearTimeout(autoDwellTimer);
              autoDwellTimer = null;
            }
            clearAutoTimers();
          }
        },
        { threshold: [0, 0.65, 0.9] }
      );
      previewIO.observe(stageEl);
    }

    // 仅在桌面鼠标设备上启用悬停暂停，防止手机端轻点手机框触发合成 mouseenter 误打断自动轮播
    const canHover = window.matchMedia && window.matchMedia("(hover: hover) and (pointer: fine)").matches;
    if (showcaseCard && canHover) {
      showcaseCard.addEventListener("mouseenter", () => {
        isAutoPausedByHover = true;
        clearAutoTimers();
      });
      showcaseCard.addEventListener("mouseleave", () => {
        isAutoPausedByHover = false;
        scheduleAutoAdvance();
      });
    }

    document.addEventListener("visibilitychange", () => {
      if (document.hidden) {
        clearAutoTimers();
      } else {
        scheduleAutoAdvance();
      }
    });

    // 顶栏悬浮投影与底边动态粗细阅读进度线（rAF 节流 + 停滚 180ms 平滑收细）
    const siteHeaderEl = document.querySelector(".site-header");
    const headerProgressEl = document.getElementById("header-progress");
    if (headerProgressEl) {
      let progressTicking = false;
      let scrollIdleTimer = null;
      const updateHeaderProgress = () => {
        progressTicking = false;
        const y = window.scrollY;
        const maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
        const ratio = Math.max(0, Math.min(1, y / maxScroll));
        headerProgressEl.style.transform = `scaleX(${ratio.toFixed(4)})`;
        if (siteHeaderEl) {
          siteHeaderEl.classList.toggle("is-scrolled", y > 4);
        }
      };
      window.addEventListener(
        "scroll",
        () => {
          if (siteHeaderEl) {
            siteHeaderEl.classList.add("is-scrolling");
            if (scrollIdleTimer) clearTimeout(scrollIdleTimer);
            scrollIdleTimer = setTimeout(() => {
              siteHeaderEl.classList.remove("is-scrolling");
              scrollIdleTimer = null;
            }, 420);
          }
          if (!progressTicking) {
            progressTicking = true;
            requestAnimationFrame(updateHeaderProgress);
          }
        },
        { passive: true }
      );
      window.addEventListener("resize", updateHeaderProgress, { passive: true });
      requestAnimationFrame(updateHeaderProgress);
    }

    initDots();
    applyLang(currentLang, false);
    setTab("preview");
    updateHeroScrim();
    requestAnimationFrame(() => {
      checkMetaWrap();
      const { inView, outView } = getViewportCascadeTargets();
      playViewportCascade(inView, outView);
      blobController.replay();
    });
    if (document.fonts && document.fonts.ready) {
      document.fonts.ready.then(() => {
        checkMetaWrap();
        syncPreviewStageHeight();
      });
    }

    window.addEventListener("resize", () => {
      updateHeroScrim();
      checkMetaWrap();
      scheduleSyncStageHeight();
      const aLang = document.querySelector(".lang-btn.active");
      if (aLang) positionPill(langSlider, aLang, langPill);
      const aTab = document.querySelector(".seg-tab-btn.active");
      if (aTab) positionPill(viewSwitch, aTab, viewPill);
    });
  });
})();
