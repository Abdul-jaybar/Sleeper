/* Sleeper web demo. One file, no build step. Everything stays in this browser. */
(() => {
  "use strict";

  // ---------- Small helpers ----------
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
  const lerp = (a, b, t) => a + (b - a) * t;
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const uid = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36);

  function clockParts(d) {
    let h = d.getHours();
    const m = d.getMinutes();
    const ap = h >= 12 ? "PM" : "AM";
    h = h % 12 || 12;
    return { hm: `${h}:${String(m).padStart(2, "0")}`, ap };
  }
  const clockText = (d) => { const p = clockParts(d); return `${p.hm} ${p.ap}`; };
  function sleepText(ms) {
    const total = Math.max(0, Math.round(ms / 60000));
    const h = Math.floor(total / 60), m = total % 60;
    if (!h) return `${m}m`;
    return m ? `${h}h ${m}m` : `${h}h`;
  }
  const dayName = (d) => d.toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" });
  function scoreColor(s) { return s >= 85 ? "var(--mint)" : s >= 70 ? "var(--dawn)" : s >= 50 ? "var(--sunrise)" : "var(--ember)"; }
  function scoreHex(s) { return s >= 85 ? "#73e6c2" : s >= 70 ? "#ffa361" : s >= 50 ? "#ff784d" : "#ff291a"; }

  function haptic(pattern = 10) { try { navigator.vibrate && navigator.vibrate(pattern); } catch (_) {} }

  let toastTimer;
  function toast(msg) {
    const t = $("#toast");
    t.textContent = msg;
    t.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.classList.remove("show"), 2600);
  }

  // ---------- Saved state ----------
  const KEY = "sleeper-demo-v1";
  const defaults = {
    onboarded: false, name: "", goal: 8,
    alarmOn: true, alarmH: 7, alarmM: 0,
    dawn: 30, smart: 20, mode: "timelapse",
    sleepSound: "brown", wakeSound: "chords",
    interval: 30, front: false, boost: true, red: false,
    nights: [], zzz: {}, myPosts: [],
  };
  let S = { ...defaults };
  try { S = { ...defaults, ...JSON.parse(localStorage.getItem(KEY) || "{}") }; } catch (_) {}
  const save = () => { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch (_) {} };

  // ---------- Frame storage (IndexedDB) ----------
  const DB = {
    db: null,
    open() {
      if (this.db) return Promise.resolve(this.db);
      return new Promise((res, rej) => {
        const req = indexedDB.open("sleeper-frames", 1);
        req.onupgradeneeded = () => {
          const store = req.result.createObjectStore("frames", { autoIncrement: true });
          store.createIndex("night", "night");
        };
        req.onsuccess = () => { this.db = req.result; res(this.db); };
        req.onerror = () => rej(req.error);
      });
    },
    async put(night, i, blob) {
      try {
        const db = await this.open();
        db.transaction("frames", "readwrite").objectStore("frames").add({ night, i, blob });
      } catch (_) {}
    },
    async get(night) {
      try {
        const db = await this.open();
        return await new Promise((res) => {
          const out = [];
          const req = db.transaction("frames").objectStore("frames").index("night").openCursor(IDBKeyRange.only(night));
          req.onsuccess = () => {
            const c = req.result;
            if (c) { out.push(c.value); c.continue(); } else res(out.sort((a, b) => a.i - b.i).map((f) => f.blob));
          };
          req.onerror = () => res(out);
        });
      } catch (_) { return []; }
    },
    async remove(night) {
      try {
        const db = await this.open();
        const req = db.transaction("frames", "readwrite").objectStore("frames").index("night").openCursor(IDBKeyRange.only(night));
        req.onsuccess = () => { const c = req.result; if (c) { c.delete(); c.continue(); } };
      } catch (_) {}
    },
    async clear() {
      try { const db = await this.open(); db.transaction("frames", "readwrite").objectStore("frames").clear(); } catch (_) {}
    },
  };

  // ---------- Starfield ----------
  const Stars = (() => {
    const c = $("#stars"), ctx = c.getContext("2d");
    let stars = [], w = 0, h = 0, on = true;
    function size() {
      const dpr = Math.min(2, devicePixelRatio || 1);
      w = innerWidth; h = innerHeight;
      c.width = w * dpr; c.height = h * dpr;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      stars = Array.from({ length: Math.round((w * h) / 5200) }, () => ({
        x: Math.random() * w, y: Math.random() * h * 0.85, r: Math.random() * 1.2 + 0.2,
        p: Math.random() * Math.PI * 2, s: 0.4 + Math.random() * 1.2,
      }));
    }
    function draw(t) {
      if (on) {
        ctx.clearRect(0, 0, w, h);
        for (const s of stars) {
          const a = 0.25 + 0.55 * (0.5 + 0.5 * Math.sin(s.p + (t / 1000) * s.s));
          ctx.globalAlpha = a;
          ctx.fillStyle = "#fff";
          ctx.beginPath(); ctx.arc(s.x, s.y, s.r, 0, Math.PI * 2); ctx.fill();
        }
        ctx.globalAlpha = 1;
      }
      requestAnimationFrame(draw);
    }
    addEventListener("resize", size);
    size(); requestAnimationFrame(draw);
    return { set(v) { on = v; c.style.display = v ? "" : "none"; } };
  })();

  // ---------- Sound (all synthesised, like the app) ----------
  const Sound = (() => {
    let ctx, master, nodes = [], timers = [];
    function ac() {
      if (!ctx) {
        const AC = window.AudioContext || window.webkitAudioContext;
        ctx = new AC();
        master = ctx.createGain();
        master.gain.value = 0;
        master.connect(ctx.destination);
      }
      if (ctx.state === "suspended") ctx.resume();
      return ctx;
    }
    function noiseBuffer(kind) {
      const c = ac(), len = c.sampleRate * 4;
      const b = c.createBuffer(1, len, c.sampleRate), d = b.getChannelData(0);
      let last = 0, b0 = 0, b1 = 0, b2 = 0;
      for (let i = 0; i < len; i++) {
        const white = Math.random() * 2 - 1;
        if (kind === "brown") { last = (last + 0.02 * white) / 1.02; d[i] = last * 3.2; }
        else { b0 = 0.99765 * b0 + white * 0.099; b1 = 0.963 * b1 + white * 0.2965; b2 = 0.57 * b2 + white * 1.0527; d[i] = (b0 + b1 + b2 + white * 0.1848) * 0.11; }
      }
      // Smooth the loop seam.
      for (let i = 0; i < 2000; i++) { const t = i / 2000; d[i] = d[i] * t + d[len - 2000 + i] * (1 - t); }
      return b;
    }
    function loopNoise(kind, filterType, freq, gain) {
      const c = ac(), src = c.createBufferSource();
      src.buffer = noiseBuffer(kind); src.loop = true;
      const f = c.createBiquadFilter(); f.type = filterType; f.frequency.value = freq;
      const g = c.createGain(); g.gain.value = gain;
      src.connect(f).connect(g).connect(master);
      src.start();
      nodes.push(src);
      return g;
    }
    function note(freq, start, dur, vol, type = "sine") {
      const c = ac(), o = c.createOscillator(), g = c.createGain();
      o.type = type; o.frequency.value = freq;
      g.gain.setValueAtTime(0, start);
      g.gain.linearRampToValueAtTime(vol, start + Math.min(0.9, dur * 0.3));
      g.gain.exponentialRampToValueAtTime(0.0001, start + dur);
      o.connect(g).connect(master);
      o.start(start); o.stop(start + dur + 0.05);
    }
    function chirp(start) {
      const c = ac(), o = c.createOscillator(), g = c.createGain();
      const base = 2200 + Math.random() * 1800;
      o.frequency.setValueAtTime(base, start);
      o.frequency.exponentialRampToValueAtTime(base * (1.2 + Math.random() * 0.5), start + 0.07);
      o.frequency.exponentialRampToValueAtTime(base * 0.8, start + 0.14);
      g.gain.setValueAtTime(0, start);
      g.gain.linearRampToValueAtTime(0.12, start + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, start + 0.16);
      o.connect(g).connect(master); o.start(start); o.stop(start + 0.2);
    }
    const chords = [[220, 277.2, 329.6, 440], [196, 246.9, 293.7, 392], [174.6, 220, 261.6, 349.2], [196, 246.9, 329.6, 392]];
    const penta = [523.3, 587.3, 659.3, 784, 880, 1046.5, 1174.7];
    function repeat(fn, every) { fn(); timers.push(setInterval(fn, every)); }

    const voices = {
      brown: () => loopNoise("brown", "lowpass", 900, 0.9),
      rain: () => { loopNoise("pink", "highpass", 1200, 0.55); loopNoise("pink", "lowpass", 500, 0.35); },
      ocean: () => {
        const g = loopNoise("brown", "lowpass", 700, 0.6);
        const c = ac(), lfo = c.createOscillator(), depth = c.createGain();
        lfo.frequency.value = 0.08; depth.gain.value = 0.45;
        lfo.connect(depth).connect(g.gain); lfo.start(); nodes.push(lfo);
      },
      chords: () => { let i = 0; repeat(() => { const t = ac().currentTime + 0.05; chords[i++ % chords.length].forEach((f, k) => { note(f, t + k * 0.12, 5.5, 0.09, "triangle"); note(f * 2, t + k * 0.12, 4, 0.025); }); }, 4800); },
      chimes: () => repeat(() => { const t = ac().currentTime + 0.05; for (let k = 0; k < 3; k++) { const f = penta[(Math.random() * penta.length) | 0]; note(f, t + k * 0.45, 3.2, 0.12); note(f * 2.76, t + k * 0.45, 1.2, 0.02); } }, 2600),
      chorus: () => { loopNoise("pink", "bandpass", 1800, 0.05); repeat(() => { const t = ac().currentTime; const n = 2 + ((Math.random() * 4) | 0); for (let k = 0; k < n; k++) chirp(t + k * (0.18 + Math.random() * 0.1)); }, 1700); },
    };

    function stopNow() {
      timers.forEach(clearInterval); timers = [];
      nodes.forEach((n) => { try { n.stop(); } catch (_) {} }); nodes = [];
    }
    return {
      unlock() { const c = ac(); const o = c.createOscillator(), g = c.createGain(); g.gain.value = 0; o.connect(g).connect(c.destination); o.start(); o.stop(c.currentTime + 0.05); },
      play(voice, fadeIn = 4, vol = 0.8) {
        const c = ac();
        stopNow();
        master.gain.cancelScheduledValues(c.currentTime);
        master.gain.setValueAtTime(0.0001, c.currentTime);
        master.gain.linearRampToValueAtTime(vol, c.currentTime + fadeIn);
        if (voices[voice]) voices[voice]();
      },
      fadeOut(sec = 2) {
        if (!ctx) return;
        const c = ctx;
        master.gain.cancelScheduledValues(c.currentTime);
        master.gain.setValueAtTime(master.gain.value, c.currentTime);
        master.gain.linearRampToValueAtTime(0, c.currentTime + sec);
        const myTimers = timers, myNodes = nodes; timers = []; nodes = [];
        setTimeout(() => { myTimers.forEach(clearInterval); myNodes.forEach((n) => { try { n.stop(); } catch (_) {} }); }, sec * 1000 + 100);
      },
      stop: stopNow,
      get ctx() { return ac(); },
    };
  })();

  const SLEEP_SOUNDS = { off: "Silence", brown: "Brown noise", rain: "Soft rain", ocean: "Ocean" };
  const WAKE_SOUNDS = { chorus: "Dawn chorus", chords: "Warm chords", ocean: "Ocean swell", chimes: "Chimes" };

  // ---------- Scoring (same rules as the iPhone app) ----------
  function phasesOf(night) {
    let still = 0, light = 0, restless = 0;
    for (const b of night.buckets) {
      const lvl = Math.max(b.m, b.n * 0.6);
      if (lvl < 0.08) still++; else if (lvl < 0.3) light++; else restless++;
    }
    const total = Math.max(1, still + light + restless);
    return { still: still / total, light: light / total, restless: restless / total };
  }
  function scoreOf(night, goal, previous) {
    const hours = (night.end - night.start) / 3600000;
    const duration = 50 * clamp(hours / goal, 0, 1);
    const ph = phasesOf(night);
    const calm = 25 * clamp(1 - ph.restless * 2.2, 0, 1);
    const snoreFrac = night.buckets.length ? night.buckets.filter((b) => b.s).length / night.buckets.length : 0;
    const quiet = 15 * clamp(1 - snoreFrac * 3 - night.disturb * 0.03, 0, 1);
    const bed = (d) => { const x = new Date(d); let m = x.getHours() * 60 + x.getMinutes(); if (m < 12 * 60) m += 1440; return m; };
    const prev = previous.filter((p) => p.id !== night.id).slice(0, 7);
    let steady = 8;
    if (prev.length) {
      const avg = prev.reduce((a, p) => a + bed(p.start), 0) / prev.length;
      const off = Math.abs(bed(night.start) - avg);
      steady = 10 * clamp(1 - (off - 30) / 90, 0, 1);
    }
    const parts = { duration: Math.round(duration), calm: Math.round(calm), quiet: Math.round(quiet), steady: Math.round(steady) };
    return { ...parts, total: parts.duration + parts.calm + parts.quiet + parts.steady };
  }
  // Nights in a row (ending today or yesterday) that reached most of the goal.
  function streak() {
    const wakeDay = (t) => { const d = new Date(t); d.setHours(0, 0, 0, 0); return d.getTime(); };
    const good = new Set(S.nights.filter((x) => (x.end - x.start) / 3600000 >= S.goal * 0.85).map((x) => wakeDay(x.end)));
    let day = wakeDay(Date.now());
    if (!good.has(day)) day -= 86400000;
    let n = 0;
    while (good.has(day)) { n++; day = wakeDay(day - 43200000); }
    return n;
  }
  function verdict(score, hours) {
    if (hours >= S.goal * 0.95 && score >= 85) return "A full, calm night. Flex it.";
    if (hours >= S.goal * 0.95) return "You hit your goal.";
    if (score >= 70) return "Solid night, a little short.";
    if (hours < 5) return "A short one. Early night tonight?";
    return "A restless night.";
  }

  // ---------- Camera and microphone ----------
  const Sensors = {
    stream: null, video: $("#cam"), grabCanvas: document.createElement("canvas"), small: document.createElement("canvas"),
    analyser: null, prevGrid: null, baseline: 0.15, lowRun: 0,
    async open({ video, audio, front }) {
      this.close();
      const want = {};
      if (video) want.video = { facingMode: front ? "user" : "environment", width: { ideal: 720 }, height: { ideal: 1280 } };
      if (audio) want.audio = { echoCancellation: false, noiseSuppression: false, autoGainControl: false };
      if (!video && !audio) return { video: false, audio: false };
      let gotVideo = false, gotAudio = false;
      try {
        this.stream = await navigator.mediaDevices.getUserMedia(want);
        gotVideo = this.stream.getVideoTracks().length > 0;
        gotAudio = this.stream.getAudioTracks().length > 0;
      } catch (_) {
        // Try one at a time so a "no" to the camera still lets the mic work.
        if (audio) { try { this.stream = await navigator.mediaDevices.getUserMedia({ audio: want.audio }); gotAudio = true; } catch (_) {} }
      }
      if (gotVideo) { this.video.srcObject = this.stream; this.video.muted = true; try { await this.video.play(); } catch (_) {} }
      if (gotAudio) {
        const c = Sound.ctx, src = c.createMediaStreamSource(this.stream);
        this.analyser = c.createAnalyser(); this.analyser.fftSize = 2048;
        src.connect(this.analyser);
      }
      this.prevGrid = null;
      return { video: gotVideo, audio: gotAudio };
    },
    stopAudio() {
      if (this.stream) this.stream.getAudioTracks().forEach((t) => t.stop());
      this.analyser = null;
    },
    close() {
      if (this.stream) this.stream.getTracks().forEach((t) => t.stop());
      this.stream = null; this.analyser = null; this.video.srcObject = null;
    },
    motion() {
      const v = this.video;
      if (!v.videoWidth) return null;
      const c = this.small, cols = 32, rows = 24;
      c.width = cols; c.height = rows;
      const x = c.getContext("2d", { willReadFrequently: true });
      x.drawImage(v, 0, 0, cols, rows);
      const d = x.getImageData(0, 0, cols, rows).data;
      const grid = new Uint8Array(cols * rows);
      for (let i = 0; i < grid.length; i++) grid[i] = (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) | 0;
      const prev = this.prevGrid; this.prevGrid = grid;
      if (!prev) return 0;
      let diff = 0, changed = 0;
      for (let i = 0; i < grid.length; i++) { const dd = Math.abs(grid[i] - prev[i]); diff += dd; if (dd > 12) changed++; }
      const avg = diff / grid.length / 255, area = changed / grid.length;
      return clamp(Math.max(0, (avg - 0.01) * 10) * 0.4 + area * 1.6, 0, 1);
    },
    sound() {
      const a = this.analyser;
      if (!a) return null;
      const buf = new Float32Array(a.fftSize);
      a.getFloatTimeDomainData(buf);
      let sum = 0; for (const v of buf) sum += v * v;
      const db = 20 * Math.log10(Math.max(Math.sqrt(sum / buf.length), 1e-6));
      const level = clamp((db + 65) / 50, 0, 1);
      const freq = new Float32Array(a.frequencyBinCount);
      a.getFloatFrequencyData(freq);
      const hz = Sound.ctx.sampleRate / a.fftSize;
      let low = 0, all = 0;
      for (let i = 1; i < freq.length; i++) { const p = Math.pow(10, freq[i] / 10); all += p; if (i * hz >= 60 && i * hz <= 500) low += p; }
      const lowRatio = all ? low / all : 0;
      const loud = level > this.baseline + 0.12 && level > 0.3;
      this.lowRun = loud && lowRatio > 0.55 ? this.lowRun + 1 : 0;
      const disturbance = level > 0.55 && level - this.baseline > 0.3;
      this.baseline = this.baseline * 0.99 + level * 0.01;
      return { level, snoreLike: this.lowRun >= 2, disturbance };
    },
    grab(dateForBadge, alarm, boost) {
      const W = 360, H = 520, c = this.grabCanvas;
      c.width = W; c.height = H;
      const x = c.getContext("2d");
      const v = this.video;
      if (v.videoWidth) {
        const scale = Math.max(W / v.videoWidth, H / v.videoHeight);
        const w = v.videoWidth * scale, h = v.videoHeight * scale;
        x.filter = boost ? "brightness(1.7) contrast(1.15) saturate(0.85)" : "none";
        x.drawImage(v, (W - w) / 2, (H - h) / 2, w, h);
        x.filter = "none";
      } else {
        drawDreamFrame(x, W, H, dateForBadge);
      }
      drawBadge(x, W, H, dateForBadge, alarm);
      return new Promise((r) => c.toBlob((b) => r(b), "image/jpeg", 0.72));
    },
  };

  // When the camera is off or blocked, the demo still makes a timelapse: a calm animated night sky.
  function drawDreamFrame(x, W, H, d) {
    const t = d.getTime() / 1000 / 60; // minutes
    const g = x.createLinearGradient(0, 0, 0, H);
    g.addColorStop(0, "#07081a"); g.addColorStop(1, "#1d1440");
    x.fillStyle = g; x.fillRect(0, 0, W, H);
    const seed = (n) => { const s = Math.sin(n * 999.1) * 43758.5; return s - Math.floor(s); };
    for (let i = 0; i < 70; i++) {
      x.globalAlpha = 0.3 + 0.5 * seed(i + 1);
      x.fillStyle = "#fff";
      x.fillRect(((seed(i) * W + t * 0.6 * (1 + seed(i + 3))) % W), seed(i + 7) * H * 0.7, 1.5, 1.5);
    }
    x.globalAlpha = 1;
    // A sleeper under a blanket, turning now and then.
    const turn = Math.sin(t / 37) * 0.5 + Math.sin(t / 11) * 0.15;
    x.save(); x.translate(W / 2, H * 0.72); x.rotate(turn * 0.12);
    x.fillStyle = "#2b2560"; x.beginPath(); x.ellipse(0, 0, W * 0.38, 46, 0, 0, Math.PI * 2); x.fill();
    x.fillStyle = "#3a3178"; x.beginPath(); x.ellipse(-W * 0.3 + turn * 20, -24, 30, 26, 0, 0, Math.PI * 2); x.fill();
    x.restore();
  }
  function drawBadge(x, W, H, d, alarm) {
    const pad = 14, text = clockText(d);
    x.font = "600 20px ui-rounded, -apple-system, system-ui, sans-serif";
    const tw = x.measureText(text).width;
    const bw = tw + 46, bh = 36, bx = pad, by = H - pad - bh;
    x.fillStyle = "rgba(0,0,0,0.45)";
    roundRect(x, bx, by, bw, bh, 12); x.fill();
    x.fillStyle = "#ffa361"; x.beginPath(); x.arc(bx + 17, by + bh / 2, 5, 0, Math.PI * 2); x.fill();
    x.fillStyle = "#fff"; x.fillText(text, bx + 30, by + 25);
    x.font = "800 13px ui-rounded, -apple-system, system-ui, sans-serif";
    x.fillStyle = "rgba(255,255,255,0.75)";
    x.fillText("SLEEPER", W - pad - x.measureText("SLEEPER").width, by + 24);
  }
  function roundRect(x, X, Y, w, h, r) { x.beginPath(); x.moveTo(X + r, Y); x.arcTo(X + w, Y, X + w, Y + h, r); x.arcTo(X + w, Y + h, X, Y + h, r); x.arcTo(X, Y + h, X, Y, r); x.arcTo(X, Y, X + w, Y, r); x.closePath(); }

  // ---------- Screen wake lock ----------
  const Wake = {
    lock: null,
    async on() { try { this.lock = await navigator.wakeLock.request("screen"); } catch (_) { this.lock = null; } },
    off() { try { this.lock && this.lock.release(); } catch (_) {} this.lock = null; },
  };

  // ---------- One night ----------
  const Night = {
    active: false, phase: "idle", demo: false,
    rec: null, t0: 0, timer: null, lastBucket: 0, acc: null, frames: 0, nextFrame: 0, lastSnore: 0, lastDist: 0,
    virtual() {
      const r = (performance.now() - this.t0) / 1000;
      if (!this.demo) return new Date(this.rec.start + r * 1000 + this.snoozeShift);
      // Demo: 60 s cover 11:00 PM → 6:30 AM, the next 20 s are the sunrise to 7:00 AM.
      const start = this.rec.start, sunriseAt = this.alarm - 30 * 60000;
      if (r <= 60) return new Date(lerp(start, sunriseAt, r / 60));
      if (r <= 80) return new Date(lerp(sunriseAt, this.alarm, (r - 60) / 20));
      return new Date(this.alarm + (r - 80) * 1000);
    },
    async start(demo) {
      if (this.active) return;
      Sound.unlock();
      this.demo = demo;
      const now = new Date();
      let start = now.getTime(), alarm = null;
      if (demo) {
        const s = new Date(now); s.setHours(23, 0, 0, 0); if (s > now) s.setDate(s.getDate() - 1);
        start = s.getTime(); alarm = start + 8 * 3600000;
      } else if (S.alarmOn) {
        const a = new Date(now); a.setHours(S.alarmH, S.alarmM, 0, 0); if (a <= now) a.setDate(a.getDate() + 1);
        alarm = a.getTime();
      }
      this.alarm = alarm;
      this.dawnMs = demo ? 30 * 60000 : S.dawn * 60000;
      this.smartMs = demo ? 0 : S.smart * 60000;
      this.snoozeShift = 0;
      this.rec = { id: uid(), start, end: null, alarm, mode: S.mode, buckets: [], disturb: 0, snores: 0, frames: 0, demo, smartWoke: false, mood: null };
      this.acc = { m: 0, mp: 0, mc: 0, n: 0, nc: 0, s: false };
      this.recent = [];
      this.frames = 0;
      this.redraw = 0;

      showScreen("night");
      $("#demoBanner").hidden = !demo;
      $("#night").classList.toggle("red", !!S.red);
      Stars.set(false);
      await Wake.on();

      const wantVideo = S.mode === "timelapse";
      const got = await Sensors.open({ video: wantVideo, audio: true, front: S.front });
      this.filming = wantVideo;
      this.camera = got.video;
      this.listening = got.audio;
      if (wantVideo && !got.video) toast("No camera, so your timelapse will be a dreamy night sky");

      if (S.sleepSound !== "off") Sound.play(S.sleepSound, 6, 0.35);
      this.sleepSoundEnds = demo ? 40 : 30 * 60;

      this.t0 = performance.now();
      this.lastBucket = this.t0;
      this.nextFrame = 0;
      this.active = true;
      this.phase = "sleeping";
      haptic([20, 80, 14, 120, 8]);
      clearInterval(this.timer);
      this.timer = setInterval(() => this.tick(), demo ? 250 : 1000);
      NightUI.begin();
      this.tick();
    },
    async tick() {
      if (!this.active) return;
      const nowP = performance.now(), r = (nowP - this.t0) / 1000;
      const v = this.virtual();

      // Sensors once a second.
      if (!this._lastSense || nowP - this._lastSense >= 1000) {
        this._lastSense = nowP;
        let m = this.camera ? Sensors.motion() : null;
        let s = this.listening ? Sensors.sound() : null;
        if (this.demo && this.phase === "sleeping") {
          // A phone lying still on a nightstand sees almost nothing in 60 seconds, so the demo adds a made-up night on top.
          const f = r / 60, cycle = Math.pow(Math.max(0, Math.sin(f * Math.PI * 5.2)), 6);
          const synth = clamp(0.04 + cycle * 0.5 + (Math.random() < 0.06 ? 0.4 : 0) + (f < 0.08 ? 0.3 : 0), 0, 1);
          m = Math.max(m || 0, synth);
          const fakeSnore = f > 0.3 && f < 0.5 && Math.random() < 0.25;
          s = s ? { ...s, snoreLike: s.snoreLike || fakeSnore } : { level: 0.12 + cycle * 0.25 + (fakeSnore ? 0.3 : 0), snoreLike: fakeSnore, disturbance: false };
        }
        if (m != null) this.addMove(m);
        if (s) {
          this.acc.n += s.level; this.acc.nc++;
          if (s.snoreLike && nowP - this.lastSnore > 5000) { this.lastSnore = nowP; this.acc.s = true; this.rec.snores++; }
          if (s.disturbance && nowP - this.lastDist > 20000) { this.lastDist = nowP; this.rec.disturb++; }
          this.level = s.level;
        }
      }
      // A bucket per real minute, or per real second in the demo.
      if (nowP - this.lastBucket >= (this.demo ? 1000 : 60000)) { this.lastBucket = nowP; this.closeBucket(v); }

      // Timelapse frames.
      if (this.filming && r >= this.nextFrame && (this.phase === "sleeping" || this.phase === "sunrise")) {
        this.nextFrame = r + (this.demo ? 0.6 : S.interval);
        const i = this.frames++;
        Sensors.grab(v, this.alarm, S.boost).then((blob) => { if (blob) { DB.put(this.rec.id, i, blob); this.rec.frames = Math.max(this.rec.frames, i + 1); } });
      }

      if (r >= this.sleepSoundEnds && this.phase === "sleeping" && S.sleepSound !== "off" && !this.soundFaded) { this.soundFaded = true; Sound.fadeOut(this.demo ? 3 : 90); }

      if (this.alarm) {
        const alarm = this.alarm + this.snoozeShift, sunriseStart = alarm - this.dawnMs;
        const t = v.getTime();
        if (this.phase === "sleeping") {
          if (this.dawnMs > 0 && t >= sunriseStart) this.toSunrise();
          else if (t >= alarm) this.ring(false);
          else this.checkSmart(t, alarm);
        } else if (this.phase === "sunrise") {
          const p = this.dawnMs > 0 ? clamp((t - sunriseStart) / this.dawnMs, 0, 1) : 1;
          SunUI.set(p, v);
          if (t >= alarm) this.ring(false); else this.checkSmart(t, alarm);
        } else if (this.phase === "ringing") {
          SunUI.set(1, v);
          if (!this._lastBuzz || nowP - this._lastBuzz > 3000) { this._lastBuzz = nowP; haptic([60, 60, 60]); }
        }
      }
      if (this.phase === "sleeping") NightUI.update(v);
    },
    addMove(m) { this.acc.m += m; this.acc.mp = Math.max(this.acc.mp, m); this.acc.mc++; this.recent.push(m); if (this.recent.length > 120) this.recent.shift(); },
    closeBucket(v) {
      const a = this.acc;
      const m = a.mc ? Math.min(1, (a.m / a.mc) * 0.6 + a.mp * 0.4) : 0;
      const n = a.nc ? a.n / a.nc : 0;
      this.rec.buckets.push({ t: Math.round((v.getTime() - this.rec.start) / 60000), m: +m.toFixed(3), n: +n.toFixed(3), s: a.s });
      this.acc = { m: 0, mp: 0, mc: 0, n: 0, nc: 0, s: false };
    },
    checkSmart(t, alarm) {
      if (!this.smartMs || t < alarm - this.smartMs || this.recent.length < 60) return;
      if (this.recent.slice(-120).filter((x) => x > 0.35).length >= 8) { this.rec.smartWoke = true; this.ring(true); }
    },
    toSunrise() {
      this.phase = "sunrise";
      // iPhone Safari plays sound quietly through the earpiece while the mic is open, so the mic stops at dawn.
      Sensors.stopAudio(); this.listening = false;
      if (!this.soundFaded && S.sleepSound !== "off") { this.soundFaded = true; Sound.fadeOut(this.demo ? 2 : 20); }
      SunUI.begin(false);
    },
    ring(smart) {
      if (this.phase === "ringing") return;
      this.phase = "ringing";
      Sensors.stopAudio(); this.listening = false;
      Sound.play(S.wakeSound, this.demo ? 6 : 40, 0.9);
      SunUI.begin(true, smart);
    },
    snooze() {
      if (this.phase !== "ringing") return;
      Sound.fadeOut(1.5);
      haptic(15);
      if (this.demo) {
        // Jump the demo clock back so the sunrise replays for 10 seconds.
        this.t0 = performance.now() - 70 * 1000;
      } else {
        this.snoozeShift = Date.now() + 9 * 60000 - this.alarm;
        this.dawnMs = Math.min(this.dawnMs, 9 * 60000);
      }
      this.phase = this.dawnMs > 0 ? "sunrise" : "sleeping";
      if (this.phase === "sunrise") SunUI.begin(false); else { showScreen("night"); NightUI.begin(); }
      toast("Snoozed for 9 minutes");
    },
    async finish() {
      if (!this.active) return;
      this.active = false;
      clearInterval(this.timer);
      const v = this.virtual();
      if (this.acc.mc || this.acc.nc) this.closeBucket(v);
      Sound.fadeOut(1.2);
      Sensors.close();
      Wake.off();
      this.rec.end = v.getTime();
      this.rec.frames = this.frames;
      this.phase = "idle";
      const prev = [...S.nights].sort((a, b) => b.start - a.start);
      const sc = scoreOf(this.rec, S.goal, prev);
      this.rec.score = sc.total; this.rec.parts = sc;
      S.nights.unshift(this.rec);
      save();
      haptic([10, 40, 20]);
      Stars.set(true);
      await sleep(150);
      Summary.open(this.rec, true);
    },
    async cancel() {
      this.active = false; clearInterval(this.timer); Sound.stop(); Sensors.close(); Wake.off(); this.phase = "idle";
      DB.remove(this.rec.id); Stars.set(true); showScreen("app");
    },
  };

  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "visible" && Night.active) Wake.on(); });

  // ---------- Night screen ----------
  const NightUI = {
    hideTimer: null, dim: 0, shift: 0,
    begin() {
      showScreen("night");
      this.showControls();
      this.status();
    },
    update(v) {
      const p = clockParts(v);
      $("#clockTime").textContent = p.hm;
      let sub = Night.alarm ? `Alarm ${clockText(new Date(Night.alarm + Night.snoozeShift))}` : "No alarm";
      if (Night.alarm) sub += ` · ${sleepText(Night.alarm + Night.snoozeShift - v.getTime())} to go`;
      $("#clockSub").textContent = sub;
      // Drift the clock a little every few minutes so it never burns into the screen.
      const minute = Math.floor(v.getTime() / 180000);
      if (minute !== this.shift) { this.shift = minute; const dx = ((minute * 37) % 21) - 10, dy = ((minute * 53) % 31) - 15; $("#nightClock").style.transform = `translate(${dx}px, calc(-60% + ${dy}px))`; }
      if (++Night.redraw % 4 === 0) this.status();
    },
    status() {
      const pills = [];
      if (Night.filming) pills.push(`<span class="pill"><i class="rec"></i>${Night.camera ? "Filming" : "Dream timelapse"} · ${Night.frames}</span>`);
      if (Night.listening) pills.push(`<span class="pill">🎙 Listening${Night.rec.snores ? ` · ${Night.rec.snores} snore${Night.rec.snores > 1 ? "s" : ""}` : ""}</span>`);
      else pills.push(`<span class="pill">🎙 Mic off</span>`);
      $("#statusRow").innerHTML = pills.join("");
    },
    showControls() {
      $("#nightControls").classList.remove("hide");
      clearTimeout(this.hideTimer);
      this.hideTimer = setTimeout(() => $("#nightControls").classList.add("hide"), 8000);
    },
  };

  (function wireNight() {
    const scr = $("#night");
    let y0 = null, dim0 = 0, moved = false;
    scr.addEventListener("pointerdown", (e) => { if (e.target.closest("button")) return; y0 = e.clientY; dim0 = NightUI.dim; moved = false; });
    scr.addEventListener("pointermove", (e) => {
      if (y0 == null) return;
      const dy = e.clientY - y0;
      if (Math.abs(dy) > 8) moved = true;
      if (moved) { NightUI.dim = clamp(dim0 + dy / 500, 0, 0.8); $("#dimmer").style.opacity = NightUI.dim; }
    });
    scr.addEventListener("pointerup", (e) => {
      if (y0 == null) return;
      y0 = null;
      if (!moved && !e.target.closest("button")) {
        const c = $("#nightControls");
        if (c.classList.contains("hide")) NightUI.showControls(); else c.classList.add("hide");
      }
    });
    $("#redBtn").onclick = () => { S.red = !S.red; save(); scr.classList.toggle("red", S.red); haptic(8); NightUI.showControls(); };
    $("#nightInfo").onclick = () => sheetLimits();

    const hold = $("#holdEnd"), circle = $("circle", hold);
    let raf = null, t0 = 0;
    const C = 182.2, DUR = 1200;
    const step = (t) => {
      const p = clamp((t - t0) / DUR, 0, 1);
      circle.style.strokeDashoffset = C * (1 - p);
      if (p >= 1) { raf = null; circle.style.strokeDashoffset = C; Night.finish(); return; }
      raf = requestAnimationFrame(step);
    };
    const down = (e) => { e.preventDefault(); haptic(8); t0 = performance.now(); raf = requestAnimationFrame(step); NightUI.showControls(); };
    const up = () => { if (raf) { cancelAnimationFrame(raf); raf = null; } circle.style.transition = "stroke-dashoffset 0.4s"; circle.style.strokeDashoffset = C; setTimeout(() => (circle.style.transition = ""), 400); };
    hold.addEventListener("pointerdown", down);
    hold.addEventListener("pointerup", up);
    hold.addEventListener("pointerleave", up);
    hold.addEventListener("pointercancel", up);
  })();

  // ---------- Sunrise screen ----------
  const SKY_TOP = [[0, 0, 0], [13, 6, 24], [59, 29, 74], [143, 110, 200], [255, 199, 154]];
  const SKY_BOT = [[0, 0, 0], [58, 10, 6], [184, 64, 31], [255, 154, 82], [255, 217, 160]];
  function ramp(stops, p) {
    const x = clamp(p, 0, 1) * (stops.length - 1), i = Math.min(stops.length - 2, Math.floor(x)), t = x - i;
    const a = stops[i], b = stops[i + 1];
    return `rgb(${Math.round(lerp(a[0], b[0], t))},${Math.round(lerp(a[1], b[1], t))},${Math.round(lerp(a[2], b[2], t))})`;
  }
  const SunUI = {
    begin(ringing, smart) {
      showScreen("sunrise");
      $("#wakeActions").hidden = !ringing;
      $("#wakeEarly").hidden = ringing;
      $("#wakeGreet").textContent = ringing ? (smart ? "You were stirring, so it's time" : "Good morning") : "The sun is coming up";
      if (ringing) {
        const slept = Night.virtual().getTime() - Night.rec.start;
        $("#wakeSlept").textContent = `You slept ${sleepText(slept)}`;
      } else $("#wakeSlept").textContent = "Stay in bed. Let the light wake you.";
      resetSlide();
    },
    set(p, v) {
      // Light rises slowly at first, like real dawn.
      const light = 0.02 + 0.98 * Math.pow(p, 2.2);
      $("#sky").style.background = `linear-gradient(180deg, ${ramp(SKY_TOP, light)} 0%, ${ramp(SKY_BOT, light)} 100%)`;
      const sun = $("#sunball");
      sun.style.top = `${lerp(105, 52, Math.pow(p, 0.8))}%`;
      sun.style.opacity = 0.15 + 0.85 * light;
      sun.style.background = `radial-gradient(circle, rgba(255,247,225,${0.4 + 0.6 * light}) 0%, rgba(255,170,100,${0.55 * light}) 18%, rgba(255,120,77,0) 45%)`;
      $("#wakeTime").textContent = clockParts(v).hm;
      const bright = light > 0.62;
      $("#sunrise").classList.toggle("bright", bright);
      $("#wakeTime").style.color = bright ? "rgba(58,26,10,0.9)" : `rgba(255,255,255,${0.35 + 0.6 * light})`;
    },
  };
  function resetSlide() { const k = $("#slideKnob"); k.style.transition = "transform 0.4s var(--spring)"; k.style.transform = "translateX(0)"; }
  (function wireSlide() {
    const slide = $("#slide"), knob = $("#slideKnob");
    let x0 = null, max = 0;
    knob.addEventListener("pointerdown", (e) => { x0 = e.clientX; max = slide.clientWidth - knob.clientWidth - 12; knob.style.transition = "none"; knob.setPointerCapture(e.pointerId); });
    knob.addEventListener("pointermove", (e) => { if (x0 == null) return; const dx = clamp(e.clientX - x0, 0, max); knob.style.transform = `translateX(${dx}px)`; });
    const end = (e) => {
      if (x0 == null) return;
      const dx = clamp(e.clientX - x0, 0, max); x0 = null;
      if (dx > max * 0.8) { knob.style.transition = "transform 0.25s"; knob.style.transform = `translateX(${max}px)`; haptic([10, 30, 10]); Night.finish(); }
      else resetSlide();
    };
    knob.addEventListener("pointerup", end);
    knob.addEventListener("pointercancel", end);
    $("#snooze").onclick = () => Night.snooze();
    $("#wakeEarly").onclick = () => Night.finish();
  })();

  // ---------- Morning summary ----------
  const Summary = {
    player: null,
    async open(night, morning) {
      showScreen("summary");
      const hours = (night.end - night.start) / 3600000;
      const ph = phasesOf(night);
      const parts = night.parts || scoreOf(night, S.goal, S.nights);
      const blobs = night.frames ? await DB.get(night.id) : [];
      const wake = new Date(night.end), bed = new Date(night.start);
      const snoreMins = night.buckets.filter((b) => b.s).length;
      const body = $("#sumBody");
      body.innerHTML = `
        <div class="sum-top">
          <span class="eyebrow">${morning ? "Good morning" : dayName(wake)}${night.demo ? " · demo night" : ""}</span>
          <button class="btn ghost" style="width:auto;padding:9px 16px" id="sumDone">Done</button>
        </div>
        <div class="sum-hero"><div class="h">${sleepText(night.end - night.start)}</div><p>${verdict(parts.total, hours)}</p></div>
        ${blobs.length ? `<div class="player" id="player"><canvas></canvas><span class="count">${blobs.length} frames</span><div class="paused">❚❚</div>
          <div class="speeds"><button data-f="6">½×</button><button data-f="12" class="on">1×</button><button data-f="24">2×</button><button data-f="48">4×</button></div></div>` : ""}
        <div class="card score-card">
          <div class="ring"><svg width="120" height="120"><circle class="track" cx="60" cy="60" r="52"/><circle class="val" id="ringVal" cx="60" cy="60" r="52" stroke="${scoreHex(parts.total)}" stroke-dasharray="326.7" stroke-dashoffset="326.7"/></svg>
            <div class="num"><div><b id="scoreNum">0</b><small>score</small></div></div></div>
          <div class="bars">
            ${bar("Duration", parts.duration, 50, "var(--dawn)")}${bar("Calm", parts.calm, 25, "var(--dusk)")}${bar("Quiet", parts.quiet, 15, "var(--mint)")}${bar("Steady bedtime", parts.steady, 10, "var(--sunrise)")}
          </div>
        </div>
        <div class="card chart"><span class="label">Your night</span>${nightChart(night)}
          <div class="legend"><span style="--c:var(--dusk)">Movement</span><span style="--c:var(--mint)">Noise</span><span style="--c:var(--dawn)">Snore guess</span></div>
          <div class="phase-strip">${phaseStrip(night)}</div>
          <div class="legend"><span style="--c:#3b3a8a">Still ${Math.round(ph.still * 100)}%</span><span style="--c:var(--dusk)">Light ${Math.round(ph.light * 100)}%</span><span style="--c:var(--sunrise)">Restless ${Math.round(ph.restless * 100)}%</span></div>
          <p class="disclaimer">Sleep phases are estimates from movement and sound, not a medical reading.</p>
        </div>
        <div class="stats">
          <div class="tile"><small>Bedtime</small><b>${clockText(bed)}</b></div>
          <div class="tile"><small>Woke up</small><b>${clockText(wake)}</b></div>
          <div class="tile"><small>Snore guesses</small><b>${snoreMins}</b></div>
          <div class="tile"><small>Loud moments</small><b>${night.disturb}</b></div>
        </div>
        <div class="card"><span class="label">How do you feel?</span>
          <div class="moods">${["😫", "😕", "😐", "🙂", "🤩"].map((e, i) => `<button data-mood="${i}" class="${night.mood === i ? "on" : ""}">${e}</button>`).join("")}</div>
        </div>
        <div class="card"><span class="label">Share the flex</span>
          <button class="btn glow" id="postFriends" style="margin-top:12px">${S.myPosts.includes(night.id) ? "Posted to friends ✓" : "Post to friends"}</button>
          <div class="share-row"><button class="btn ghost" id="shareCard">Story card</button>${blobs.length ? `<button class="btn ghost" id="shareVideo">Save video</button>` : `<button class="btn ghost" id="shareNumbers">Numbers only</button>`}</div>
        </div>
        <button class="danger" id="deleteNight" style="width:100%">Delete this night</button>`;
      body.parentElement.scrollTop = 0;

      // Score ring and count-up.
      requestAnimationFrame(() => requestAnimationFrame(() => { $("#ringVal").style.strokeDashoffset = 326.7 * (1 - parts.total / 100); }));
      countUp($("#scoreNum"), parts.total, 1400);

      if (blobs.length) this.player = new Player($("#player"), blobs); else this.player = null;

      $("#sumDone").onclick = () => this.close();
      $$(".moods button", body).forEach((b) => (b.onclick = () => { night.mood = +b.dataset.mood; save(); $$(".moods button", body).forEach((x) => x.classList.toggle("on", x === b)); haptic(8); }));
      $("#postFriends").onclick = () => sheetPost(night);
      $("#shareCard").onclick = () => shareCard(night, false);
      if ($("#shareNumbers")) $("#shareNumbers").onclick = () => shareCard(night, true);
      if ($("#shareVideo")) $("#shareVideo").onclick = () => this.player && this.player.export();
      $("#deleteNight").onclick = () => sheetConfirm("Delete this night?", "The timelapse and stats are removed from this phone.", "Delete", () => {
        S.nights = S.nights.filter((n) => n.id !== night.id); save(); DB.remove(night.id); this.close(); toast("Night deleted");
      });
    },
    close() { if (this.player) this.player.stop(); this.player = null; showScreen("app"); renderAll(); },
  };
  function bar(name, v, max, c) { return `<div class="sbar"><small><span>${name}</span><span>${v}/${max}</span></small><div class="t"><i style="width:${(v / max) * 100}%;background:${c}"></i></div></div>`; }
  function countUp(el, to, ms) { const t0 = performance.now(); const f = (t) => { const p = clamp((t - t0) / ms, 0, 1); el.textContent = Math.round(to * (1 - Math.pow(1 - p, 3))); if (p < 1) requestAnimationFrame(f); }; requestAnimationFrame(f); }

  function nightChart(night) {
    const W = 340, H = 120, b = night.buckets;
    if (b.length < 2) return `<p class="sub">Not enough of the night was recorded for a chart.</p>`;
    const T = Math.max(1, b[b.length - 1].t);
    const X = (t) => (t / T) * W;
    const smooth = (arr, k) => arr.map((_, i) => { const s = arr.slice(Math.max(0, i - k), i + k + 1); return s.reduce((a, x) => a + x, 0) / s.length; });
    const m = smooth(b.map((x) => x.m), 1), n = smooth(b.map((x) => x.n), 1);
    const pts = (arr) => arr.map((v, i) => `${X(b[i].t).toFixed(1)},${(H - 8 - v * (H - 20)).toFixed(1)}`).join(" ");
    const area = `M0,${H} L${pts(m).split(" ").join(" L")} L${W},${H} Z`;
    const snores = b.filter((x) => x.s).map((x) => `<circle cx="${X(x.t).toFixed(1)}" cy="10" r="3.5" fill="#ffa361"/>`).join("");
    const startD = new Date(night.start), endD = new Date(night.end);
    return `<svg viewBox="0 0 ${W} ${H + 18}" style="margin-top:10px">
      <defs><linearGradient id="mg" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="#8f7dff" stop-opacity=".7"/><stop offset="1" stop-color="#8f7dff" stop-opacity="0"/></linearGradient></defs>
      <path d="${area}" fill="url(#mg)"/>
      <polyline points="${pts(n)}" fill="none" stroke="#73e6c2" stroke-width="1.6" stroke-opacity=".85"/>
      ${snores}
      <text x="0" y="${H + 15}" fill="rgba(255,255,255,.45)" font-size="11">${clockText(startD)}</text>
      <text x="${W}" y="${H + 15}" fill="rgba(255,255,255,.45)" font-size="11" text-anchor="end">${clockText(endD)}</text>
    </svg>`;
  }
  function phaseStrip(night) {
    const b = night.buckets; if (!b.length) return "";
    const T = Math.max(1, b[b.length - 1].t);
    let prevT = 0;
    return b.map((x) => {
      const lvl = Math.max(x.m, x.n * 0.6);
      const c = lvl < 0.08 ? "#3b3a8a" : lvl < 0.3 ? "#8f7dff" : "#ff784d";
      const w = ((x.t - prevT) / T) * 100 || 100 / b.length; prevT = x.t;
      return `<i style="width:${w}%;background:${c}"></i>`;
    }).join("");
  }

  // Timelapse player: draws the saved frames on a canvas in a loop.
  class Player {
    constructor(el, blobs) {
      this.el = el; this.canvas = $("canvas", el); this.fps = 12; this.i = 0; this.paused = false; this.images = [];
      this.urls = blobs.map((b) => URL.createObjectURL(b));
      this.ready = Promise.all(this.urls.map((u) => new Promise((r) => { const im = new Image(); im.onload = () => r(im); im.onerror = () => r(null); im.src = u; }))).then((ims) => { this.images = ims.filter(Boolean); });
      this.ready.then(() => { const im = this.images[0]; if (im) { this.canvas.width = im.naturalWidth; this.canvas.height = im.naturalHeight; } this.loop(); });
      el.addEventListener("click", (e) => { if (e.target.closest("button")) return; this.paused = !this.paused; el.classList.toggle("is-paused", this.paused); haptic(6); });
      $$(".speeds button", el).forEach((b) => (b.onclick = () => { this.fps = +b.dataset.f; $$(".speeds button", el).forEach((x) => x.classList.toggle("on", x === b)); haptic(6); }));
      this.alive = true;
    }
    loop() {
      let last = 0;
      const f = (t) => {
        if (!this.alive) return;
        if (!this.paused && t - last >= 1000 / this.fps && this.images.length) {
          last = t;
          this.canvas.getContext("2d").drawImage(this.images[this.i], 0, 0);
          this.i = (this.i + 1) % this.images.length;
        }
        requestAnimationFrame(f);
      };
      requestAnimationFrame(f);
    }
    stop() { this.alive = false; this.urls.forEach((u) => URL.revokeObjectURL(u)); }
    async export() {
      await this.ready;
      if (!window.MediaRecorder || !this.canvas.captureStream) { toast("This browser can't save video. The iPhone app can."); return; }
      const types = ["video/mp4;codecs=avc1", "video/mp4", "video/webm;codecs=vp9", "video/webm"];
      const type = types.find((t) => MediaRecorder.isTypeSupported(t));
      if (!type) { toast("This browser can't save video. The iPhone app can."); return; }
      toast("Making your video…");
      const c = document.createElement("canvas"); c.width = this.canvas.width; c.height = this.canvas.height;
      const x = c.getContext("2d");
      const stream = c.captureStream(30), rec = new MediaRecorder(stream, { mimeType: type, videoBitsPerSecond: 4e6 });
      const chunks = []; rec.ondataavailable = (e) => e.data.size && chunks.push(e.data);
      const done = new Promise((r) => (rec.onstop = r));
      rec.start();
      for (const im of this.images) { x.drawImage(im, 0, 0); await sleep(1000 / 15); }
      await sleep(300); rec.stop(); await done;
      const blob = new Blob(chunks, { type: type.split(";")[0] });
      const file = new File([blob], `sleeper-night.${type.includes("mp4") ? "mp4" : "webm"}`, { type: blob.type });
      await shareOrDownload(file, "My night on Sleeper");
    }
  }

  async function shareOrDownload(file, title) {
    try {
      if (navigator.canShare && navigator.canShare({ files: [file] })) { await navigator.share({ files: [file], title }); return; }
    } catch (e) { if (e && e.name === "AbortError") return; }
    const a = document.createElement("a"); a.href = URL.createObjectURL(file); a.download = file.name; document.body.appendChild(a); a.click(); a.remove();
    toast("Saved to your downloads");
  }

  // Story card: 1080 × 1920, like the app's share card.
  async function shareCard(night, numbersOnly) {
    const c = document.createElement("canvas"); c.width = 1080; c.height = 1920;
    const x = c.getContext("2d");
    const g = x.createLinearGradient(0, 0, 0, 1920);
    g.addColorStop(0, "#08091a"); g.addColorStop(0.55, "#211646"); g.addColorStop(1, "#ff784d");
    x.fillStyle = g; x.fillRect(0, 0, 1080, 1920);
    for (let i = 0; i < 160; i++) { x.globalAlpha = Math.random() * 0.7; x.fillStyle = "#fff"; x.fillRect(Math.random() * 1080, Math.random() * 1100, 3, 3); }
    x.globalAlpha = 1;
    const sun = x.createRadialGradient(540, 1980, 20, 540, 1980, 700);
    sun.addColorStop(0, "rgba(255,240,210,0.95)"); sun.addColorStop(0.4, "rgba(255,163,97,0.6)"); sun.addColorStop(1, "rgba(255,120,77,0)");
    x.fillStyle = sun; x.fillRect(0, 1100, 1080, 820);
    const font = (w, s) => `${w} ${s}px ui-rounded, -apple-system, system-ui, sans-serif`;
    x.textAlign = "center"; x.fillStyle = "rgba(255,255,255,0.7)"; x.font = font(700, 44);
    x.fillText((numbersOnly || !S.name ? "Last night" : `${S.name}'s night`).toUpperCase(), 540, 360);
    x.fillStyle = "#fff"; x.font = font(200, 260);
    x.fillText(sleepText(night.end - night.start), 540, 660);
    x.font = font(600, 56); x.fillStyle = scoreHex(night.score);
    x.fillText(`Sleep score ${night.score}`, 540, 800);
    // Movement wave.
    const b = night.buckets;
    if (b.length > 1) {
      const T = Math.max(1, b[b.length - 1].t);
      x.beginPath(); x.moveTo(140, 1100);
      b.forEach((p) => x.lineTo(140 + (p.t / T) * 800, 1100 - p.m * 180));
      x.lineTo(940, 1100); x.closePath();
      x.fillStyle = "rgba(143,125,255,0.45)"; x.fill();
    }
    x.font = font(600, 40); x.fillStyle = "rgba(255,255,255,0.8)";
    x.fillText(`${clockText(new Date(night.start))}  →  ${clockText(new Date(night.end))}`, 540, 1200);
    x.font = font(800, 54); x.fillStyle = "#1a0d05";
    x.fillText("☾ SLEEPER", 540, 1800);
    const blob = await new Promise((r) => c.toBlob(r, "image/png"));
    await shareOrDownload(new File([blob], "sleeper-night.png", { type: "image/png" }), "My night on Sleeper");
  }

  // ---------- Sample friends ----------
  const FRIENDS = [
    { name: "Maya Chen", ini: "MC", a: "a1", h: 9.2, score: 93, cap: "Phone on charge, mind off. 9 hours 😮‍💨", ago: "2h", zzz: 14, c: [["Jordan", "how"], ["Leo", "teach me"]] },
    { name: "Jordan Ali", ini: "JA", a: "a2", h: 5.4, score: 58, cap: "Exam week. Don't look at my timelapse.", ago: "3h", zzz: 6, c: [["Maya", "go to bed 😭"]] },
    { name: "Sam Rivera", ini: "SR", a: "a3", h: 7.9, score: 84, cap: "Woke up with the sunrise, felt unreal", ago: "5h", zzz: 9, c: [] },
    { name: "Priya N", ini: "PN", a: "a4", h: 8.3, score: 88, cap: "Starfish pose from 3 to 5 AM apparently", ago: "6h", zzz: 21, c: [["Sam", "the starfish 😂"], ["Maya", "iconic"]] },
    { name: "Leo Park", ini: "LP", a: "a5", h: 6.6, score: 71, cap: "Snored for 12 minutes according to this thing", ago: "8h", zzz: 4, c: [] },
  ];
  function wave(seed) {
    const pts = []; let v = 0.2;
    for (let i = 0; i <= 40; i++) { const r = Math.sin(seed * 9.1 + i * 1.7) * 0.5 + Math.sin(seed + i * 0.43) * 0.5; v = clamp(0.12 + Math.abs(r) * 0.6 * (i % 9 === 0 ? 1.6 : 1), 0, 1); pts.push(`${(i / 40) * 300},${(70 - v * 60).toFixed(1)}`); }
    return `<svg viewBox="0 0 300 70" preserveAspectRatio="none" style="width:100%;height:100%"><polyline points="0,70 ${pts.join(" ")} 300,70" fill="rgba(143,125,255,.3)" stroke="#8f7dff" stroke-width="2"/></svg>`;
  }
  function renderFriends() {
    $("#asleepNow").innerHTML = `<div class="asleep">${FRIENDS.slice(1, 4).map((f) => `<div class="who"><div class="ring"><span class="avatar ${f.a}">${f.ini}</span></div>${esc(f.name.split(" ")[0])}</div>`).join("")}<div class="who" style="justify-content:center;color:var(--sec)">asleep now</div></div>`;
    const mine = S.nights.filter((n) => S.myPosts.includes(n.id)).map((n) => ({
      name: S.name || "You", ini: (S.name || "You").slice(0, 2).toUpperCase(), a: "a1", h: (n.end - n.start) / 3600000, score: n.score, cap: n.caption || "", ago: "now", zzz: 0, c: [], mineId: n.id, anon: n.anonPost,
    }));
    const posts = [...mine, ...FRIENDS];
    $("#feed").innerHTML = posts.map((p, i) => {
      const k = p.mineId || p.name, on = !!S.zzz[k];
      return `<div class="card post rise">
        <div class="post-head"><span class="avatar ${p.a}">${esc(p.ini)}</span><div class="who"><b>${esc(p.name)}</b><small>${p.ago} ago</small></div></div>
        <div class="post-big"><span class="h">${sleepText(p.h * 3600000)}</span><span style="color:var(--sec)">slept</span><span class="score" style="background:${scoreHex(p.score)}22;color:${scoreHex(p.score)}">${p.score}</span></div>
        ${p.anon ? "" : `<div class="post-media">${wave(i + 1)}<span class="tl-badge">▶ timelapse</span></div>`}
        ${p.cap ? `<p class="post-cap">${esc(p.cap)}</p>` : ""}
        <div class="post-foot"><button class="post-zzz ${on ? "on" : ""}" data-k="${esc(k)}"><span class="z">💤</span><span>${p.zzz + (on ? 1 : 0)}</span></button><button class="comments" data-i="${i}">💬 ${p.c.length}</button></div>
      </div>`;
    }).join("");
    $$(".post-zzz").forEach((b) => (b.onclick = () => {
      const k = b.dataset.k; S.zzz[k] = !S.zzz[k]; save();
      b.classList.toggle("on", S.zzz[k]);
      const n = $("span:last-child", b); n.textContent = +n.textContent + (S.zzz[k] ? 1 : -1);
      b.classList.remove("pop"); void b.offsetWidth; if (S.zzz[k]) { b.classList.add("pop"); haptic([8, 30, 8]); }
    }));
    $$(".comments").forEach((b) => (b.onclick = () => { const p = posts[+b.dataset.i]; openSheet(`<h3>Comments</h3>${p.c.length ? p.c.map(([w, t]) => `<div class="comment"><b>${esc(w)}</b>${esc(t)}</div>`).join("") : `<p>No comments yet.</p>`}<p class="sub">Comments are sample data in this demo.</p>`); }));

    const mineWeek = weekHours();
    const board = [...FRIENDS.map((f) => ({ name: f.name, ini: f.ini, a: f.a, hrs: +(f.h * 6.3).toFixed(1) })), { name: S.name || "You", ini: (S.name || "You").slice(0, 2).toUpperCase(), a: "a1", hrs: +mineWeek.toFixed(1), me: true }].sort((a, b) => b.hrs - a.hrs);
    const top = Math.max(...board.map((x) => x.hrs), 1);
    $("#board").innerHTML = `<div class="card">${board.map((r, i) => `<div class="board-row"><span class="rank">${i + 1}</span><span class="avatar ${r.a}">${esc(r.ini)}</span><div style="flex:1"><b style="font-size:15px">${esc(r.name)}${r.me ? " (you)" : ""}</b><div class="bar"><i style="width:${(r.hrs / top) * 100}%;animation-delay:${i * 0.06}s"></i></div></div><span class="hrs">${r.hrs}h</span>${!r.me && r.hrs < 40 ? `<button class="nudge" data-n="${esc(r.name)}">Nudge</button>` : ""}</div>`).join("")}</div><p class="sub" style="text-align:center">Hours slept in the last 7 days</p>`;
    $$(".nudge").forEach((b) => (b.onclick = () => { b.textContent = "Nudged"; b.disabled = true; haptic(10); toast(`You nudged ${b.dataset.n.split(" ")[0]} to sleep earlier`); }));
  }
  function weekHours() { const since = Date.now() - 7 * 86400000; return S.nights.filter((n) => n.end > since).reduce((a, n) => a + (n.end - n.start) / 3600000, 0); }

  // ---------- Tonight tab ----------
  function renderTonight() {
    const h = new Date().getHours();
    $("#greeting").textContent = `${h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening"}${S.name ? `, ${S.name}` : ""}`;
    $("#streakChip").textContent = `🔥 ${streak()}`;
    $("#alarmOn").checked = S.alarmOn;
    $("#alarmCard").classList.toggle("off", !S.alarmOn);
    const a = new Date(); a.setHours(S.alarmH, S.alarmM, 0, 0); if (a <= new Date()) a.setDate(a.getDate() + 1);
    const p = clockParts(a);
    $("#alarmTime").innerHTML = `${p.hm} <small>${p.ap}</small>`;
    const left = a - Date.now();
    $("#alarmSummary").textContent = S.dawn ? `Sunrise starts ${clockText(new Date(a - S.dawn * 60000))} · ${sleepText(left)} if you sleep now` : `${sleepText(left)} if you sleep now`;
    chips("#dawnChips", [0, 10, 20, 30, 45], "dawn", (v) => (v ? `${v}m` : "Off"));
    chips("#smartChips", [0, 10, 20, 30], "smart", (v) => (v ? `${v}m` : "Off"));
    $$(".mode").forEach((m) => m.classList.toggle("on", m.dataset.mode === S.mode));
    $("#frameBtn").hidden = S.mode !== "timelapse";
    fillSelect("#sleepSound", SLEEP_SOUNDS, S.sleepSound);
    fillSelect("#wakeSound", WAKE_SOUNDS, S.wakeSound);
    const last = [...S.nights].sort((x, y) => y.start - x.start)[0];
    $("#lastNight").innerHTML = last ? `<button class="card rise night-row" id="openLast" style="width:100%"><div class="d"><span class="label">Last night</span><b style="font-size:22px;display:block;margin-top:4px">${sleepText(last.end - last.start)}</b><small>${dayName(new Date(last.end))}${last.frames ? ` · ${last.frames} frames` : ""}</small></div><span class="s" style="background:${scoreHex(last.score)}22;color:${scoreHex(last.score)}">${last.score}</span></button>` : "";
    if (last) $("#openLast").onclick = () => Summary.open(last, false);
  }
  function chips(sel, values, key, label) {
    const box = $(sel);
    if (!box.dataset.built) {
      box.innerHTML = `<span class="chip-ind"></span>` + values.map((v) => `<button class="chip" data-v="${v}">${label(v)}</button>`).join("");
      box.dataset.built = 1;
      $$(".chip", box).forEach((b) => (b.onclick = () => { S[key] = +b.dataset.v; save(); haptic(6); renderTonight(); }));
    }
    const on = $$(".chip", box).find((b) => +b.dataset.v === S[key]) || $(".chip", box);
    $$(".chip", box).forEach((b) => b.classList.toggle("on", b === on));
    const ind = $(".chip-ind", box);
    requestAnimationFrame(() => { ind.style.left = on.offsetLeft + "px"; ind.style.width = on.offsetWidth + "px"; });
  }
  function fillSelect(sel, map, val) {
    const s = $(sel);
    if (!s.options.length) s.innerHTML = Object.entries(map).map(([k, v]) => `<option value="${k}">${v}</option>`).join("");
    s.value = val;
  }

  // ---------- You tab ----------
  function renderYou() {
    $("#youName").textContent = S.name || "You";
    const nights = [...S.nights].sort((a, b) => b.start - a.start);
    if (!nights.length) {
      $("#youBody").innerHTML = `<div class="empty"><div class="moon">🌙</div><p>Your nights will show up here.<br>Start one tonight, or try the demo night.</p><button class="btn ghost" id="sampleWeek" style="margin-top:16px">Fill in a sample week</button></div>`;
      $("#sampleWeek").onclick = () => { sampleWeek(); renderAll(); toast("Added 12 sample nights"); };
      return;
    }
    const recent = nights.slice(0, 7);
    const avgH = recent.reduce((a, n) => a + (n.end - n.start), 0) / recent.length;
    const avgS = Math.round(recent.reduce((a, n) => a + n.score, 0) / recent.length);
    // Last 7 days bars.
    const days = [...Array(7)].map((_, i) => { const d = new Date(); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() - (6 - i)); return d; });
    const hoursOn = (d) => nights.filter((n) => new Date(n.end).toDateString() === d.toDateString()).reduce((a, n) => a + (n.end - n.start) / 3600000, 0);
    const vals = days.map(hoursOn), top = Math.max(10, ...vals);
    const W = 320, H = 130, bw = 26;
    const barsSvg = vals.map((v, i) => { const x = 14 + i * ((W - 28) / 6) - bw / 2; const h = (v / top) * (H - 20); return `<rect x="${x + 0}" y="${H - h}" width="${bw}" height="${Math.max(h, 2)}" rx="8" fill="${v >= S.goal ? "#ffa361" : "rgba(143,125,255,.75)"}"><animate attributeName="height" from="0" to="${Math.max(h, 2)}" dur=".8s" begin="${i * 0.05}s" fill="freeze"/><animate attributeName="y" from="${H}" to="${H - h}" dur=".8s" begin="${i * 0.05}s" fill="freeze"/></rect><text x="${x + bw / 2}" y="${H + 16}" fill="rgba(255,255,255,.45)" font-size="11" text-anchor="middle">${days[i].toLocaleDateString(undefined, { weekday: "narrow" })}</text>`; }).join("");
    const goalY = H - (S.goal / top) * (H - 20);
    // Heatmap: 12 weeks.
    const cells = [];
    const start = new Date(); start.setHours(12, 0, 0, 0); start.setDate(start.getDate() - 83 - start.getDay());
    for (let i = 0; i < 84; i++) { const d = new Date(start); d.setDate(start.getDate() + i); const h = hoursOn(d); const t = clamp(h / S.goal, 0, 1); cells.push(`<i style="animation-delay:${i * 6}ms;${h ? `background:rgba(255,${Math.round(lerp(120, 163, t))},${Math.round(lerp(140, 97, t))},${(0.2 + 0.8 * t).toFixed(2)})` : ""}"></i>`); }
    $("#youBody").innerHTML = `
      <div class="tiles"><div class="tile"><small>Streak</small><b>🔥 ${streak()}</b></div><div class="tile"><small>Average</small><b>${sleepText(avgH)}</b></div><div class="tile"><small>Score</small><b style="color:${scoreColor(avgS)}">${avgS}</b></div></div>
      <div class="card chart"><span class="label">Last 7 days</span><svg viewBox="0 0 ${W} ${H + 22}" style="margin-top:10px">${barsSvg}<line x1="0" x2="${W}" y1="${goalY}" y2="${goalY}" stroke="rgba(255,255,255,.35)" stroke-dasharray="4 5"/><text x="${W}" y="${goalY - 5}" fill="rgba(255,255,255,.5)" font-size="11" text-anchor="end">goal ${S.goal}h</text></svg></div>
      <div class="card"><span class="label">12 weeks</span><div class="heat">${cells.join("")}</div></div>
      <div class="card"><span class="label">Nights</span>${nights.slice(0, 30).map((n) => `<button class="night-row" data-id="${n.id}"><div class="d"><b>${sleepText(n.end - n.start)}</b><small>${dayName(new Date(n.end))}${n.demo ? " · demo" : ""}${n.sample ? " · sample" : ""}${n.frames ? " · 🎥" : ""}</small></div><span class="s" style="background:${scoreHex(n.score)}22;color:${scoreHex(n.score)}">${n.score}</span></button>`).join("")}</div>`;
    $$(".night-row", $("#youBody")).forEach((b) => (b.onclick = () => Summary.open(S.nights.find((n) => n.id === b.dataset.id), false)));
  }
  function sampleWeek() {
    for (let i = 1; i <= 12; i++) {
      const bed = new Date(); bed.setDate(bed.getDate() - i); bed.setHours(22 + (i % 3 === 0 ? 1 : 0), [10, 35, 50, 20][i % 4], 0, 0);
      const mins = Math.round(60 * (6.2 + ((i * 37) % 30) / 10));
      const buckets = []; for (let t = 0; t <= mins; t += 10) { const m = clamp(0.05 + Math.abs(Math.sin(t / 47 + i)) * 0.25 + (t % 90 < 10 ? 0.3 : 0), 0, 1); buckets.push({ t, m: +m.toFixed(3), n: +(0.1 + Math.abs(Math.sin(t / 31 + i * 2)) * 0.25).toFixed(3), s: (t + i * 13) % 170 < 8 }); }
      const rec = { id: uid(), start: bed.getTime(), end: bed.getTime() + mins * 60000, alarm: null, mode: "anonymous", buckets, disturb: i % 3, snores: 2, frames: 0, sample: true, mood: null };
      const sc = scoreOf(rec, S.goal, S.nights); rec.score = sc.total; rec.parts = sc;
      S.nights.push(rec);
    }
    save();
  }

  // ---------- Sheets ----------
  function openSheet(html, onClose) {
    const wrap = $("#sheetWrap"), sh = $("#sheet");
    sh.innerHTML = html; wrap.hidden = false;
    wrap.onclick = (e) => { if (e.target === wrap) closeSheet(); };
    Sheet.onClose = onClose;
  }
  const Sheet = { onClose: null };
  function closeSheet() { $("#sheetWrap").hidden = true; if (Sheet.onClose) { const f = Sheet.onClose; Sheet.onClose = null; f(); } }
  function sheetConfirm(title, text, action, fn) {
    openSheet(`<h3>${esc(title)}</h3><p>${esc(text)}</p><button class="btn glow" id="cOk" style="background:#ff5b4a">${esc(action)}</button><button class="btn ghost" id="cNo" style="margin-top:10px">Cancel</button>`);
    $("#cOk").onclick = () => { closeSheet(); fn(); };
    $("#cNo").onclick = closeSheet;
  }
  function sheetTime() {
    const hrs = [...Array(12)].map((_, i) => i + 1), mins = [...Array(12)].map((_, i) => i * 5);
    const h12 = S.alarmH % 12 || 12, ap = S.alarmH >= 12 ? "PM" : "AM";
    openSheet(`<h3>Wake up at</h3><div class="wheel">
      <select id="tH">${hrs.map((h) => `<option ${h === h12 ? "selected" : ""}>${h}</option>`).join("")}</select>
      <select id="tM">${mins.map((m) => `<option value="${m}" ${m === S.alarmM - (S.alarmM % 5) ? "selected" : ""}>${String(m).padStart(2, "0")}</option>`).join("")}</select>
      <select id="tA"><option ${ap === "AM" ? "selected" : ""}>AM</option><option ${ap === "PM" ? "selected" : ""}>PM</option></select></div>
      <button class="btn glow" id="tOk">Set alarm</button>`);
    $("#tOk").onclick = () => {
      let h = +$("#tH").value % 12; if ($("#tA").value === "PM") h += 12;
      S.alarmH = h; S.alarmM = +$("#tM").value; S.alarmOn = true; save(); closeSheet(); haptic(10); renderTonight();
    };
  }
  function sheetLimits() {
    openSheet(`<h3>About this demo</h3>
      <p>This is a web preview of the Sleeper iPhone app. It runs in your browser, so a few things work differently:</p>
      <ul class="limit-list">
        <li><b>Keep this tab open</b> with the screen on all night. The browser can't run in the background or after the phone locks.</li>
        <li><b>Screen brightness</b> can't be changed from a web page, so the sunrise brightens the picture instead of the screen.</li>
        <li><b>No backup alarm</b> if the tab closes. The iPhone app sets a real system alarm as a backup.</li>
        <li><b>Snoring</b> is a rough guess from low, loud sound. The app uses Apple's on-device sound classifier.</li>
        <li><b>Haptics and charger detection</b> aren't available to web pages on iPhone.</li>
        <li><b>Friends</b> are sample people until accounts exist.</li>
      </ul>
      <p>Your video, sound levels and nights stay in this browser. Nothing is uploaded.</p>
      <button class="btn ghost" id="lOk">Got it</button>`);
    $("#lOk").onclick = closeSheet;
  }
  function sheetPost(night) {
    if (S.myPosts.includes(night.id)) { toast("Already posted"); return; }
    openSheet(`<h3>Post to friends</h3>
      <input class="field" id="pCap" placeholder="Add a caption" maxlength="80">
      <div class="set-row"><div>Numbers only<small>Share your hours and score, not the video</small></div><label class="switch"><input type="checkbox" id="pAnon" ${night.mode === "anonymous" ? "checked" : ""}><span></span></label></div>
      <button class="btn glow" id="pGo" style="margin-top:16px">Post</button><p class="sub" style="text-align:center">In this demo your post only shows on this phone.</p>`);
    $("#pGo").onclick = () => {
      night.caption = $("#pCap").value.trim(); night.anonPost = $("#pAnon").checked;
      S.myPosts.push(night.id); save(); closeSheet(); haptic([10, 40, 10]); toast("Posted to friends");
      const b = $("#postFriends"); if (b) b.textContent = "Posted to friends ✓";
    };
  }
  async function sheetFrame() {
    openSheet(`<h3>Frame your shot</h3><div class="frame-view"><video id="fv" playsinline muted autoplay></video><span class="badge" id="fBadge"></span></div>
      <div class="set-row"><div>Front camera</div><label class="switch"><input type="checkbox" id="fFront" ${S.front ? "checked" : ""}><span></span></label></div>
      <div class="set-row"><div>Night boost<small>Brightens dark frames</small></div><label class="switch"><input type="checkbox" id="fBoost" ${S.boost ? "checked" : ""}><span></span></label></div>
      <p>Lean your phone against something on the nightstand, plugged in, with the bed in view.</p>
      <button class="btn glow" id="fOk">Looks good</button>`, () => { if (stream) stream.getTracks().forEach((t) => t.stop()); clearInterval(tick); });
    let stream = null;
    const tick = setInterval(() => { const b = $("#fBadge"); if (b) b.textContent = "● " + clockText(new Date()); }, 1000);
    const startCam = async () => {
      if (stream) stream.getTracks().forEach((t) => t.stop());
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: S.front ? "user" : "environment" } });
        const v = $("#fv"); if (!v) return; v.srcObject = stream; v.style.filter = S.boost ? "brightness(1.5) contrast(1.1)" : ""; v.style.transform = S.front ? "scaleX(-1)" : "";
      } catch (_) { const fv = $(".frame-view"); if (fv) fv.innerHTML = `<div class="empty" style="padding-top:90px">Camera access is off.<br>Allow it in your browser settings, or use Numbers only.</div>`; }
    };
    $("#fFront").onchange = (e) => { S.front = e.target.checked; save(); startCam(); };
    $("#fBoost").onchange = (e) => { S.boost = e.target.checked; save(); const v = $("#fv"); if (v) v.style.filter = S.boost ? "brightness(1.5) contrast(1.1)" : ""; };
    $("#fOk").onclick = closeSheet;
    startCam();
  }
  function sheetSettings() {
    openSheet(`<h3>Settings</h3>
      <div class="set-row"><div>Name</div><input class="field" id="sName" value="${esc(S.name)}" style="margin:0;width:55%;padding:10px 12px;font-size:16px"></div>
      <div class="set-row"><div>Sleep goal</div><select id="sGoal" class="field" style="margin:0;width:auto;padding:8px 10px">${[6, 6.5, 7, 7.5, 8, 8.5, 9, 9.5, 10].map((g) => `<option ${g === S.goal ? "selected" : ""} value="${g}">${g}h</option>`).join("")}</select></div>
      <div class="set-row"><div>Timelapse photo every<small>Longer means a shorter video and less storage</small></div><select id="sInt" class="field" style="margin:0;width:auto;padding:8px 10px">${[10, 20, 30, 60].map((g) => `<option ${g === S.interval ? "selected" : ""} value="${g}">${g}s</option>`).join("")}</select></div>
      <div class="set-row"><div>Red clock by default</div><label class="switch"><input type="checkbox" id="sRed" ${S.red ? "checked" : ""}><span></span></label></div>
      <button class="set-row" id="sAbout" style="width:100%;text-align:left"><div>About this demo<small>What the browser version can't do</small></div><span>›</span></button>
      <button class="set-row" id="sIntro" style="width:100%;text-align:left"><div>Show the intro again</div><span>›</span></button>
      <button class="danger" id="sDelete">Delete all data</button>
      <p class="disclaimer">Sleeper is for fun and better habits. It is not a medical device.</p>`);
    $("#sName").onchange = (e) => { S.name = e.target.value.trim().slice(0, 24); save(); renderAll(); };
    $("#sGoal").onchange = (e) => { S.goal = +e.target.value; save(); renderAll(); };
    $("#sInt").onchange = (e) => { S.interval = +e.target.value; save(); };
    $("#sRed").onchange = (e) => { S.red = e.target.checked; save(); };
    $("#sAbout").onclick = sheetLimits;
    $("#sIntro").onclick = () => { closeSheet(); S.onboarded = false; save(); startOnboarding(); };
    $("#sDelete").onclick = () => sheetConfirm("Delete all data?", "Every night and timelapse in this browser is removed.", "Delete everything", () => {
      const keep = { onboarded: true, name: S.name }; S = { ...defaults, ...keep }; save(); DB.clear(); renderAll(); toast("All data deleted");
    });
  }

  // ---------- Screens and tabs ----------
  function showScreen(id) {
    ["onboard", "app", "night", "sunrise", "summary"].forEach((s) => {
      const el = $("#" + s), on = s === id;
      if (on && el.hidden) { el.hidden = false; el.classList.remove("enter"); void el.offsetWidth; el.classList.add("enter"); }
      else if (!on) el.hidden = true;
    });
  }
  function go(tab) {
    $$(".tab-page").forEach((p) => (p.hidden = p.dataset.tab !== tab));
    $$(".tabbar button").forEach((b) => b.classList.toggle("on", b.dataset.go === tab));
    $(".start-bar").hidden = tab !== "tonight";
    $("#app").scrollTop = 0;
    haptic(5);
  }
  function renderAll() { renderTonight(); renderFriends(); renderYou(); }

  // ---------- Intro ----------
  function startOnboarding() {
    showScreen("onboard");
    let page = 0;
    const track = $(".ob-track"), dots = $$(".dots i"), next = $("#obNext");
    const set = () => {
      track.style.transform = `translateX(${-page * 100}%)`;
      dots.forEach((d, i) => d.classList.toggle("on", i === page));
      next.textContent = page === 3 ? "Let's sleep" : "Continue";
      if (page === 0) countUp($(".flex-num[data-count]"), 9, 1200), setTimeout(() => ($(".flex-num[data-count]").textContent = "9.2"), 1250);
      if (page === 3) setTimeout(() => $("#obName").focus(), 500);
    };
    next.onclick = () => {
      haptic(8);
      if (page < 3) { page++; set(); return; }
      S.name = $("#obName").value.trim().slice(0, 24); S.onboarded = true; save();
      showScreen("app"); go("tonight"); renderAll();
    };
    // Swipe between pages.
    let x0 = null;
    track.ontouchstart = (e) => (x0 = e.touches[0].clientX);
    track.ontouchend = (e) => { if (x0 == null) return; const dx = e.changedTouches[0].clientX - x0; x0 = null; if (dx < -50 && page < 3) { page++; set(); } else if (dx > 50 && page > 0) { page--; set(); } };
    // Animated wave on page 3.
    const path = $("#obWave"); let t = 0;
    const animate = () => { if ($("#onboard").hidden) return; t += 0.02; let d = "M0,120"; for (let i = 0; i <= 60; i++) { const x = i * 5; const y = 70 - Math.abs(Math.sin(i * 0.35 + t) * 30 + Math.sin(i * 0.11 - t * 0.7) * 18); d += ` L${x},${y.toFixed(1)}`; } path.setAttribute("d", d + " L300,120 Z"); requestAnimationFrame(animate); };
    requestAnimationFrame(animate);
    set();
  }

  // ---------- Wire up ----------
  $$(".tabbar button").forEach((b) => (b.onclick = () => go(b.dataset.go)));
  $("#alarmOn").onchange = (e) => { S.alarmOn = e.target.checked; save(); haptic(6); renderTonight(); };
  $("#alarmTime").onclick = sheetTime;
  $$(".mode").forEach((m) => (m.onclick = () => { S.mode = m.dataset.mode; save(); haptic(6); renderTonight(); }));
  $("#frameBtn").onclick = sheetFrame;
  $("#sleepSound").onchange = (e) => { S.sleepSound = e.target.value; save(); };
  $("#wakeSound").onchange = (e) => { S.wakeSound = e.target.value; save(); };
  let previewing = false;
  $("#previewSound").onclick = (e) => {
    previewing = !previewing;
    if (previewing) { Sound.play(S.wakeSound, 1.5, 0.8); e.target.textContent = "Stop preview"; setTimeout(() => { if (previewing) { previewing = false; Sound.fadeOut(1); e.target.textContent = "Preview wake sound"; } }, 9000); }
    else { Sound.fadeOut(0.6); e.target.textContent = "Preview wake sound"; }
  };
  $("#startNight").onclick = () => {
    if (!S.alarmOn) return sheetConfirm("Sleep without an alarm?", "Sleeper will film and listen until you hold to end.", "Start night", () => Night.start(false));
    Night.start(false);
  };
  $("#demoNight").onclick = () => Night.start(true);
  $("#demoPill").onclick = sheetLimits;
  $("#settingsBtn").onclick = sheetSettings;
  $$(".seg button").forEach((b) => (b.onclick = () => { $$(".seg button").forEach((x) => x.classList.toggle("on", x === b)); $("#feed").hidden = b.dataset.seg !== "feed"; $("#asleepNow").hidden = b.dataset.seg !== "feed"; $("#board").hidden = b.dataset.seg !== "board"; haptic(5); }));
  setInterval(() => { if (!$("#app").hidden) renderTonight(); }, 30000);

  // Keep the demo honest if someone reloads in the middle of a night.
  if (S.onboarded) { showScreen("app"); go("tonight"); renderAll(); } else startOnboarding();

  // For testing.
  window.__sleeper = { S, Night, Summary, sampleWeek, renderAll };
})();
