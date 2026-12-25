"""Makes every sound in Sleeper from scratch, so there is nothing to license. Needs numpy and ffmpeg.
   python3 android/tools/sounds/make.py"""
import numpy as np, subprocess, os
SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/res/raw")
rng = np.random.default_rng(7)
def buf(s): return np.zeros((int(s * SR), 2))
def add(b, sig, at, gain=1.0, pan=0.0):
    """Mix in, wrapping past the end so every file loops without a seam."""
    i = (int(at * SR) + np.arange(len(sig))) % len(b)
    np.add.at(b, (i, 0), sig * gain * np.sqrt(0.5 * (1 - pan))); np.add.at(b, (i, 1), sig * gain * np.sqrt(0.5 * (1 + pan)))
def t(s): return np.arange(int(s * SR)) / SR
def note(m): return 440 * 2 ** ((m - 69) / 12)
def reverb(b, secs=2.6, wet=0.35, tone=0.35):
    n = int(secs * SR); out = b.copy()
    for ch in range(2):
        ir = rng.standard_normal(n) * np.exp(-np.arange(n) / SR * 6.9 / secs)
        f = np.fft.rfft(ir); k = np.fft.rfftfreq(n, 1 / SR); f *= 1 / (1 + (k / (6000 * tone)) ** 2); ir = np.fft.irfft(f, n); ir /= np.sqrt((ir ** 2).sum())
        L = len(b); ir = np.pad(ir, (0, max(0, L - n)))[:L]
        out[:, ch] = b[:, ch] * (1 - wet * 0.5) + wet * np.fft.irfft(np.fft.rfft(b[:, ch]) * np.fft.rfft(ir), L)
    return out
def save(name, b, peak=0.85, q=5):
    b = b / np.abs(b).max() * peak
    p = subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(SR), "-ac", "2", "-i", "-", "-c:a", "libvorbis", "-q:a", str(q), f"{OUT}/{name}.ogg"], input=b.astype("f4").tobytes(), check=True)
def bell(f, s=3.2, bright=1.0):
    x = t(s); parts = [(1, 1, 1.0), (2.0, .42 * bright, .62), (3.01, .2 * bright, .4), (4.2, .11 * bright, .24), (5.43, .06 * bright, .16)]
    y = sum(a * np.sin(2 * np.pi * f * r * x) * np.exp(-x * 2.1 / d) for r, a, d in parts)
    return y * np.minimum(1, x / 0.006) * np.minimum(1, (s - x) / 0.05)
def pad(f, s, att=1.6, rel=2.2):
    x = t(s); y = np.zeros_like(x)
    for det in (-0.0035, 0, 0.0041):
        for h, a in ((1, 1), (2, .33), (3, .16), (4, .05)): y += a * np.sin(2 * np.pi * f * (1 + det) * h * x + rng.uniform(0, 6.28))
    return y * np.minimum(1, x / att) * np.minimum(1, (s - x) / rel) * (0.93 + 0.07 * np.sin(2 * np.pi * 0.31 * x))

def first_light():
    b = buf(24); chords = [[62, 69, 74, 78], [59, 66, 71, 74], [55, 62, 67, 71], [57, 64, 69, 73]]
    top = [[81, 78, 74, 86], [78, 83, 74, 81], [79, 74, 83, 78], [76, 81, 73, 85]]
    for c in range(4):
        add(b, pad(note(chords[c][0]), 7.2), c * 6, 0.16); add(b, pad(note(chords[c][1]), 7.2), c * 6, 0.11, 0.3)
        for i, n in enumerate(chords[c] + top[c]): add(b, bell(note(n), 3.6, 0.7), c * 6 + i * 0.75, 0.34 - 0.012 * i, [-.4, .1, .4, -.1][i % 4])
    save("first_light", reverb(b, 3.0, 0.42))
def harbour():
    b = buf(28); chords = [[45, 52, 57, 61, 64], [42, 49, 57, 61, 64], [38, 50, 57, 62, 66], [40, 52, 56, 59, 64]]
    for c in range(4):
        for i, n in enumerate(chords[c]): add(b, pad(note(n), 8.6, 1.9, 2.4), c * 7, [.34, .26, .2, .17, .13][i], (i - 2) * 0.22)
        add(b, bell(note(chords[c][-1] + 12), 5, 0.35), c * 7 + 2.6, 0.14, 0.35); add(b, bell(note(chords[c][-2] + 12), 5, 0.35), c * 7 + 4.7, 0.11, -0.35)
    n = rng.standard_normal(len(b)); f = np.fft.rfft(n); k = np.fft.rfftfreq(len(b), 1 / SR); f *= 1 / (1 + (k / 420) ** 2)
    sea = np.fft.irfft(f, len(b)); sea /= np.abs(sea).max(); sea *= 0.5 + 0.5 * np.sin(2 * np.pi * np.arange(len(b)) / SR / 7 - 1.2)
    b += sea[:, None] * 0.18
    save("harbour", reverb(b, 3.2, 0.4))
def birds():
    b = buf(26)
    def chirp(f0, f1, s, vib=0, rate=30):
        x = t(s); f = f0 + (f1 - f0) * (x / s) + vib * np.sin(2 * np.pi * rate * x)
        return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * x / s) ** 1.4
    voices = [(2900, 3900, .11, 120, 3, .16, -.6), (4300, 3500, .07, 60, 5, .1, .55), (2200, 2700, .22, 220, 2, .34, .15), (5200, 4600, .05, 0, 7, .075, -.2)]
    for v, (f0, f1, s, vib, reps, gap, pan) in enumerate(voices):
        at = rng.uniform(0, 2)
        while at < 25:
            k = rng.uniform(.94, 1.06)
            for r in range(max(1, reps + rng.integers(-1, 2))): add(b, chirp(f0 * k * (1 + .02 * r), f1 * k, s, vib), at + r * gap, 0.2 * (0.75 + .25 * rng.random()) * [1, .8, 1.1, .55][v], pan)
            at += rng.uniform(1.8, 4.2)
    for c, n in enumerate([57, 61, 64, 59]): add(b, pad(note(n), 8.2), c * 6.5, 0.12); add(b, pad(note(n - 12), 8.2), c * 6.5, 0.12)
    save("birds", reverb(b, 2.2, 0.34, 0.9))
def klaxon():
    b = buf(4)
    for bar in range(4):
        for i, f in enumerate((880, 880, 1174.7)):
            x = t(.15); y = np.tanh(2.2 * (np.sin(2 * np.pi * f * x) + .4 * np.sin(4 * np.pi * f * x) + .2 * np.sin(6 * np.pi * f * x))) * np.minimum(1, x / .004) * np.minimum(1, (.15 - x) / .02)
            add(b, y, bar + i * .2, 0.8)
    save("klaxon", b, 0.95)
def coloured(s, power):
    n = int(s * SR); k = np.fft.rfftfreq(n, 1 / SR); out = np.zeros((n, 2))
    for ch in range(2):
        f = np.fft.rfft(rng.standard_normal(n)); f[1:] /= k[1:] ** power; f[k < 25] = 0; out[:, ch] = np.fft.irfft(f, n)
    return out / np.abs(out).max()
def brown(): save("brown", coloured(30, 1.0), 0.7, 4)
def ocean():
    b = coloured(36, 0.8); hiss = coloured(36, 0.35); x = np.arange(len(b)) / SR
    swell = sum(np.maximum(0, np.sin(np.pi * ((x / 9 + o) % 1)) ** 3) * a for o, a in ((0, 1), (.42, .55))) / 1.3
    save("ocean", b * (.25 + .75 * swell)[:, None] + hiss * (swell ** 2)[:, None] * .4, 0.7, 4)
def rain():
    b = coloured(30, 0.25) * 0.55
    for _ in range(2600):
        s = rng.uniform(.004, .014); x = t(s); add(b, np.sin(2 * np.pi * rng.uniform(1400, 5200) * x) * np.exp(-x * 420), rng.uniform(0, 30), rng.uniform(.02, .2), rng.uniform(-.9, .9))
    save("rain", b, 0.6, 4)
if __name__ == "__main__":
    for f in (first_light, harbour, birds, klaxon, brown, ocean, rain): f(); print(f.__name__)
