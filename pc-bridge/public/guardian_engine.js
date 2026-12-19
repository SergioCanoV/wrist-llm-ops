/**
 * ============================================================================
 * DRAGON CYBERPET ENGINE (160x110 Circular Watch Simulator Canvas)
 * Original Sprites + Matrix Fallback (MIT License)
 * ============================================================================
 * Stages:
 *   - Stage 1 ('sentinel'): Dragon Stage 1 (Walking + Sleeping)
 *   - Stage 2 ('aegis'):    Dragon Stage 2 (Flying + Sleeping)
 *
 * Custom Local Sprites (git-ignored):
 *   Drop PNGs into `pc-bridge/public/assets/custom/` (`stage1_walk_left_1.png`, etc.)
 *   and load automatically via `/api/custom-sprites`.
 * ============================================================================
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    root.GuardianEngine = factory();
  }
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const CANVAS_W = 160;
  const CANVAS_H = 110;

  const assetImages = {};

  function preloadSprite(key, relPath) {
    if (typeof Image === 'undefined') return;
    const img = new Image();
    img.onload = () => { assetImages[key] = img; };
    img.src = relPath;
  }

  const DEFAULT_SPRITE_MAP = {
    s1_l1: 'assets/dragon_stage1_walk_left_1.png',
    s1_l2: 'assets/dragon_stage1_walk_left_2.png',
    s1_r1: 'assets/dragon_stage1_walk_right_1.png',
    s1_r2: 'assets/dragon_stage1_walk_right_2.png',
    s1_sleep: 'assets/dragon_stage1_sleeping.png',
    s2_l1: 'assets/dragon_stage2_fly_left_1.png',
    s2_l2: 'assets/dragon_stage2_fly_left_2.png',
    s2_r1: 'assets/dragon_stage2_fly_right_1.png',
    s2_r2: 'assets/dragon_stage2_fly_right_2.png',
    s2_sleep: 'assets/dragon_stage2_sleeping.png',
  };

  const CUSTOM_SPRITE_NAMES = {
    s1_l1: 'stage1_walk_left_1.png',
    s1_l2: 'stage1_walk_left_2.png',
    s1_r1: 'stage1_walk_right_1.png',
    s1_r2: 'stage1_walk_right_2.png',
    s1_sleep: 'stage1_sleeping.png',
    s2_l1: 'stage2_walk_left_1.png',
    s2_l2: 'stage2_walk_left_2.png',
    s2_r1: 'stage2_walk_right_1.png',
    s2_r2: 'stage2_walk_right_2.png',
    s2_sleep: 'stage2_sleeping.png',
  };

  if (typeof Image !== 'undefined') {
    Object.keys(DEFAULT_SPRITE_MAP).forEach((k) => preloadSprite(k, DEFAULT_SPRITE_MAP[k]));

    // Discover optional local custom overrides without 404 console noise
    if (typeof fetch !== 'undefined' && typeof window !== 'undefined' && window.location.protocol !== 'file:') {
      fetch('/api/custom-sprites')
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          if (data && Array.isArray(data.files)) {
            Object.keys(CUSTOM_SPRITE_NAMES).forEach((k) => {
              const fname = CUSTOM_SPRITE_NAMES[k];
              if (data.files.includes(fname)) {
                preloadSprite(k, 'assets/custom/' + fname);
              }
            });
          }
        })
        .catch(() => {});
    }
  }

  const SENTINEL_PAL = {
    '.': null,
    K: '#070B12',
    C: '#00E5FF',
    W: '#F0FAFF',
    B: '#1E88E5',
    D: '#0D47A1',
    S: '#B0BEC5',
    G: '#00E676',
    Y: '#FFD600',
  };

  const SENTINEL_MAP = [
    '.........KK...........',
    '........KYYK..........',
    '.........KK...........',
    '......KKKKKKKK........',
    '....KKCCCCCCCCKK......',
    '...KBBBBBBBBBBBBK.....',
    '..KBBWWWWBBBBBBBBK....',
    '..KBKKKKKKKKBBDDBK....',
    '..KBKCCWWCCKBBDDDBK...',
    '..KBKCCCCCCKBBDDDBK...',
    '..KBKKKKKKKKBBDDBK....',
    '...KBBBBBBBBBBBBK.....',
    '....KKKKKKKKKKKK......',
    '...KSSKBBBBBBKSSK.....',
    '..KSSSKBBGGBBKSSSK....',
    '..KDDDKBBGGBBKDDDK....',
    '...KK.KBBBBBBK.KK.....',
    '......KDDDDDDK........',
    '.....KBBK..KDDK.......',
    '....KBBBK...KDDK......',
    '...KSSSSK...KSSSK.....',
    '...KKKKKK...KKKKK.....',
  ];

  const SENTINEL_SLEEP_MAP = [
    '..........................',
    '..........................',
    '.......KK.................',
    '......KCCK................',
    '.......KK.KKKKKKKK........',
    '........KKBBBBBBBBKK......',
    '.......KBBWWWWBBBBBBKK....',
    '......KBKKKKKKKKBBDDDBK...',
    '......KBKDDDDDDKBBDDDDBK..',
    '......KBKCCCCCCKBBDDDDBK..',
    '......KBKKKKKKKKBBBBBBK...',
    '.....KSSKBBBBBBBBBGGBBK...',
    '....KSSSKDDDDDDDDDDDDK....',
    '....KSSSSSSSSSSSSSSSSK....',
    '.....KKKKKKKKKKKKKKKK.....',
    '..........................',
  ];

  const AEGIS_PAL = {
    '.': null,
    K: '#090A10',
    Y: '#FFD600',
    O: '#FF9100',
    R: '#FF1744',
    D: '#9B0026',
    W: '#FFFFFF',
    C: '#00E5FF',
    S: '#CFD8DC',
  };

  const AEGIS_MAP = [
    '........KK....KK..........',
    '.......KYYK..KYYK.........',
    '......KYYYYKKYYYYK........',
    '.....KYYYYYYYYYYYYK.......',
    '....KRRRRRKKKKRRRRRK......',
    '...KRRRRWWKYYKRRRRRRK.....',
    '...KRRKKKKKKKKRRRRDDK..KK.',
    '...KRRKCCWWCCKRRRDDDK.KOOK',
    '...KRRKKKKKKKKRRRDDDK.KYYK',
    '....KRRRRRRRRRRRRDDKKKOYYK',
    '..KKKSSSSSSSSSSSSKKKKOOYYK',
    '.KOOOKRRRRRRRRRRKOOOKOYYK.',
    'KOYYOKRRRWCCWRRRKOOOKYYK..',
    'KOYYOKRRRCCWWCRRKDDDKYK...',
    '.KKKK.KRRRRRRRRK.KKKKK....',
    '......KDDDDDDDDK..........',
    '.....KRRRK..KDDDK.........',
    '....KRRRRK...KDDDK........',
    '...KYYYYK.....KYYYK.......',
    '..KSSSSSK.....KSSSSK......',
    '..KKKKKKK.....KKKKKK......',
  ];

  const AEGIS_SLEEP_MAP = [
    '..............................',
    '......KK...KK.................',
    '.....KYYK.KYYK................',
    '....KYYYYYYYYYK...KKKKKK......',
    '...KRRRRRRRRRRKKKKOOOOOOKK....',
    '..KRRKKKKKKKKRRRRROOYYYYOOK...',
    '..KRRKDDDDDDKRRRRRROOYYYYOK...',
    '..KRRKYYYYYYKRRRRDDDKKKKKK....',
    '..KRRKKKKKKKKRRRRWCCWDDDDK....',
    '..KSSSRRRRRRRRRRRCCWWDDDDK....',
    '.KSSSSDDDDDDDDDDDDDDDDDDK.....',
    '.KYYYYSSSSSSSSSSSSSSSSSSK.....',
    '..KKKKKKKKKKKKKKKKKKKKKK......',
    '..............................',
  ];

  function drawMatrix(ctx, map, pal, centerX, startY, scale, flipX) {
    const rows = map.length;
    const cols = Math.max(...map.map((r) => r.length));
    const totalW = cols * scale;
    const startX = Math.round(centerX - totalW / 2);

    for (let r = 0; r < rows; r++) {
      const line = map[r];
      for (let c = 0; c < line.length; c++) {
        const ch = line[c];
        if (!ch || ch === '.' || !pal[ch]) continue;
        const drawC = flipX ? (cols - 1 - c) : c;
        ctx.fillStyle = pal[ch];
        ctx.fillRect(startX + drawC * scale, Math.round(startY + r * scale), scale, scale);
      }
    }
  }

  function renderStateFX(ctx, state, time, x, y) {
    if (state === 'sleep') {
      const t = time * 1.4;
      for (let i = 0; i < 3; i++) {
        const offset = (t + i * 0.8) % 2.4;
        const zX = Math.round(x + 12 + offset * 6);
        const zY = Math.round(Math.max(10, y + 12 - offset * 9));
        const alpha = Math.max(0, 1 - offset / 2.4);
        ctx.fillStyle = 'rgba(0, 229, 255, ' + alpha + ')';
        ctx.font = 'bold 10px monospace';
        ctx.fillText('Z', zX, zY);
      }
    } else if (state === 'alert') {
      const pulse = Math.sin(time * 14) > 0;
      const alertX = Math.round(x + 20);
      const alertY = Math.round(Math.max(14, y + 6));
      ctx.fillStyle = pulse ? '#ff1744' : '#ffd600';
      ctx.fillRect(alertX - 2, alertY - 9, 4, 6);
      ctx.fillRect(alertX - 2, alertY - 1, 4, 3);
    } else if (state === 'victory') {
      const t = time * 3.8;
      for (let i = 0; i < 5; i++) {
        const angle = i * ((Math.PI * 2) / 5) + t * 0.45;
        const dist = 26 + Math.sin(t + i) * 4;
        const sx = Math.round(x + Math.cos(angle) * dist);
        const sy = Math.round(54 + Math.sin(angle) * dist * 0.65);
        ctx.fillStyle = i % 2 === 0 ? '#ffd700' : '#00e5ff';
        ctx.fillRect(sx - 1, sy - 1, 3, 3);
      }
    } else if (state === 'deny') {
      const shakeX = Math.sin(time * 16) * 3;
      const cx = Math.round(x + 18 + shakeX);
      const cy = Math.round(Math.max(14, y + 14));
      ctx.strokeStyle = Math.sin(time * 12) > 0 ? '#FF1744' : '#FF5252';
      ctx.lineWidth = 2.5;
      ctx.beginPath();
      ctx.moveTo(cx - 5, cy - 5);
      ctx.lineTo(cx + 5, cy + 5);
      ctx.moveTo(cx + 5, cy - 5);
      ctx.lineTo(cx - 5, cy + 5);
      ctx.stroke();
    }
  }

  function renderGuardian(ctx, isStage2, state, time, centerX, dir) {
    const cx = centerX !== undefined ? centerX : CANVAS_W / 2;
    const facingRight = dir === 1;
    const isSleep = state === 'sleep';
    const isStep2 = Math.floor(time * 5.5) % 2 === 1;
    const groundY = 98;

    // Ambient plasma particles for Aegis Prime (Stage 2)
    if (isStage2 && !isSleep) {
      const particleCount = state === 'victory' ? 8 : 4;
      for (let i = 0; i < particleCount; i++) {
        const cycle = (time * 1.8 + i * 0.7) % 2.2;
        const p = cycle / 2.2;
        const ex = cx - 18 + ((i * 11 + Math.sin(time * 3 + i) * 5) % 36);
        const ey = groundY - 12 - p * 48;
        ctx.fillStyle = i % 2 === 0 ? '#FFD600' : '#FF9100';
        ctx.fillRect(Math.round(ex), Math.round(ey), 2, 2);
      }
    }

    if (isSleep) {
      const key = isStage2 ? 's2_sleep' : 's1_sleep';
      const img = assetImages[key];
      const hasImg = Boolean(img && img.complete && img.naturalWidth > 0 && img.naturalHeight > 0);
      const ratio = hasImg ? (img.naturalHeight / img.naturalWidth) : (isStage2 ? 171 / 280 : 196 / 280);
      const breath = Math.sin(time * 2.1) > 0.15 ? -1 : 0;
      const renderW = isStage2 ? 74 : 66;
      const renderH = Math.round(renderW * ratio);
      const startY = groundY - renderH + breath;

      ctx.fillStyle = 'rgba(0, 0, 0, 0.45)';
      ctx.beginPath();
      ctx.ellipse(cx, groundY + 1, renderW * 0.44, 4, 0, 0, Math.PI * 2);
      ctx.fill();

      if (hasImg) {
        ctx.drawImage(img, Math.round(cx - renderW / 2), startY, renderW, renderH);
      } else {
        drawMatrix(
          ctx,
          isStage2 ? AEGIS_SLEEP_MAP : SENTINEL_SLEEP_MAP,
          isStage2 ? AEGIS_PAL : SENTINEL_PAL,
          cx,
          startY,
          2,
          facingRight
        );
      }
      renderStateFX(ctx, 'sleep', time, cx + 8, startY + 4);
      return;
    }

    const prefix = isStage2 ? 's2' : 's1';
    const side = facingRight ? 'r' : 'l';
    const step = (state === 'walk' || state === 'alert') && isStep2 ? '2' : '1';
    const img = assetImages[`${prefix}_${side}${step}`];
    const hasImg = Boolean(img && img.complete && img.naturalWidth > 0 && img.naturalHeight > 0);
    const ratio = hasImg ? (img.naturalHeight / img.naturalWidth) : 1;

    const renderW = isStage2 ? 68 : 60;
    const renderH = Math.round(renderW * ratio);
    const hoverOffset = isStage2
      ? (Math.sin(time * 4.5) * 3.5 - 5)
      : ((state === 'walk' && isStep2) ? -2 : 0);
    const victoryJump = state === 'victory' ? Math.round(Math.abs(Math.sin(time * 9)) * -6) : 0;
    const startY = Math.round(groundY - renderH + hoverOffset + victoryJump);

    const shadowScale = isStage2 ? Math.max(0.7, 1 - Math.abs(hoverOffset) * 0.02) : 1;
    ctx.fillStyle = 'rgba(0, 0, 0, 0.45)';
    ctx.beginPath();
    ctx.ellipse(cx, groundY + 1, (isStage2 ? 23 : 19) * shadowScale, 3.8 * shadowScale, 0, 0, Math.PI * 2);
    ctx.fill();

    if (hasImg) {
      ctx.drawImage(img, Math.round(cx - renderW / 2), startY, renderW, renderH);
    } else {
      drawMatrix(
        ctx,
        isStage2 ? AEGIS_MAP : SENTINEL_MAP,
        isStage2 ? AEGIS_PAL : SENTINEL_PAL,
        cx,
        startY,
        2,
        facingRight
      );
    }

    renderStateFX(ctx, state, time, cx, startY - 2);
  }

  function renderEvolutionSequence(ctx, fromStage, toStage, progress, time, centerX, dir) {
    const cx = centerX !== undefined ? centerX : CANVAS_W / 2;
    const cy = CANVAS_H / 2 + 4;

    ctx.strokeStyle = 'rgba(0, 229, 255, ' + 0.5 * (1 - progress) + ')';
    ctx.lineWidth = 1;
    for (let i = 0; i < 8; i++) {
      const angle = (i * Math.PI) / 4 + time * 4;
      ctx.beginPath();
      ctx.moveTo(cx + Math.cos(angle) * 12, cy + Math.sin(angle) * 12);
      ctx.lineTo(cx + Math.cos(angle) * 48, cy + Math.sin(angle) * 48);
      ctx.stroke();
    }

    const ringRadius = 18 + Math.sin(progress * Math.PI) * 20;
    ctx.strokeStyle = '#ffd700';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.ellipse(cx, cy + 6, ringRadius, ringRadius * 0.42, time * 4, 0, Math.PI * 2);
    ctx.stroke();

    const activeStage = progress < 0.5 ? fromStage : toStage;
    const activeState = progress < 0.5 ? 'alert' : 'victory';
    renderGuardian(ctx, activeStage === 'aegis', activeState, time, cx, dir);

    if (progress > 0.44 && progress < 0.62) {
      const alpha = Math.sin(((progress - 0.44) / 0.18) * Math.PI) * 0.75;
      ctx.fillStyle = 'rgba(255, 255, 255, ' + alpha + ')';
      ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
    }
  }

  class CyberPetController {
    constructor(canvas, options = {}) {
      this.canvas = canvas;
      this.canvas.width = CANVAS_W;
      this.canvas.height = CANVAS_H;
      this.ctx = canvas.getContext('2d');
      this.ctx.imageSmoothingEnabled = false;

      this.stage = options.initialStage === 'aegis' ? 'aegis' : 'sentinel';
      this.state = options.initialState || 'walk';
      this.xp = options.initialXp || 0;

      this.petX = CANVAS_W / 2;
      this.petDir = -1;
      this.walkSpeed = 28;

      this.lastTime = performance.now();
      this.elapsedTime = 0;
      this.stateTimer = 0;
      this.stateDuration = 0;
      this.nextStateAfter = null;

      this.isEvolving = false;
      this.evolveFrom = null;
      this.evolveTo = null;
      this.evolveProgress = 0;
      this.evolveDuration = 2.0;

      this.idleTimeout = 180;
      this.lastInteractionTime = performance.now();

      this.onEvolution = options.onEvolution || null;
      this.onStateChange = options.onStateChange || null;

      this.isRunning = true;
      this.tick = this.tick.bind(this);
      requestAnimationFrame(this.tick);
    }

    setStage(newStage, animate = true) {
      const target = newStage === 'aegis' ? 'aegis' : 'sentinel';
      if (this.stage === target) return;
      if (animate) {
        this.startEvolution(this.stage, target);
      } else {
        this.isEvolving = false;
        this.evolveProgress = 0;
        this.stage = target;
        if (this.onEvolution) this.onEvolution(this.stage);
      }
    }

    setState(newState, durationSeconds = 0, nextState = 'walk') {
      if (this.isEvolving && newState !== 'evolve') {
        this.isEvolving = false;
        this.evolveProgress = 0;
      }
      this.state = newState;
      this.stateTimer = 0;
      this.stateDuration = durationSeconds;
      this.nextStateAfter = nextState;
      this.lastInteractionTime = performance.now();
      if (this.onStateChange) this.onStateChange(this.state, this.stage);
    }

    addApprovalXP(amount = 1) {
      this.xp += amount;
      this.lastInteractionTime = performance.now();
      return false;
    }

    startEvolution(fromStage, toStage) {
      this.isEvolving = true;
      this.evolveFrom = fromStage || this.stage;
      this.evolveTo = toStage || (this.stage === 'sentinel' ? 'aegis' : 'sentinel');
      this.evolveProgress = 0;
      this.state = 'evolve';
    }

    tick(now) {
      if (!this.isRunning) return;

      try {
        const dt = Math.min(0.1, (now - this.lastTime) / 1000);
        this.lastTime = now;
        this.elapsedTime += dt;

        if (this.stateDuration > 0) {
          this.stateTimer += dt;
          if (this.stateTimer >= this.stateDuration) {
            const next = this.nextStateAfter || 'walk';
            this.stateDuration = 0;
            this.setState(next);
          }
        }

        if ((this.state === 'walk' || this.state === 'alert') && !this.isEvolving) {
          const minX = 36;
          const maxX = CANVAS_W - 36;
          const speed = this.state === 'alert' ? this.walkSpeed * 1.2 : this.walkSpeed;
          this.petX += this.petDir * speed * dt;
          if (this.petX <= minX) {
            this.petX = minX;
            this.petDir = 1;
          } else if (this.petX >= maxX) {
            this.petX = maxX;
            this.petDir = -1;
          }
        }

        const secondsSinceInteraction = (now - this.lastInteractionTime) / 1000;
        if (this.state === 'idle' && secondsSinceInteraction > this.idleTimeout) {
          this.setState('sleep');
        }

        if (this.isEvolving) {
          this.evolveProgress += dt / this.evolveDuration;
          if (this.evolveProgress >= 1) {
            this.isEvolving = false;
            this.stage = this.evolveTo;
            this.evolveProgress = 0;
            this.setState('walk');
            if (this.onEvolution) this.onEvolution(this.stage);
          }
        }

        this.ctx.clearRect(0, 0, CANVAS_W, CANVAS_H);
        if (this.isEvolving) {
          renderEvolutionSequence(this.ctx, this.evolveFrom, this.evolveTo, this.evolveProgress, this.elapsedTime, this.petX, this.petDir);
        } else {
          renderGuardian(this.ctx, this.stage === 'aegis', this.state, this.elapsedTime, this.petX, this.petDir);
        }
      } catch (err) {
        console.error('Animation tick error:', err);
        this.isEvolving = false;
        this.evolveProgress = 0;
      }

      requestAnimationFrame(this.tick);
    }

    destroy() {
      this.isRunning = false;
    }
  }

  return {
    CANVAS_W,
    CANVAS_H,
    SENTINEL_PAL,
    SENTINEL_MAP,
    AEGIS_PAL,
    AEGIS_MAP,
    CyberPetController,
  };
});
