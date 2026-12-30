"""even.py <in.wav> <out.wav>: all recordings equally loud. Some are 40 dB quieter than others."""
import array, sys, wave
w = wave.open(sys.argv[1]); a = array.array('h', w.readframes(w.getnframes()))
e = sorted((sum(v * v for v in a[i:i + 512]) / 512) ** .5 for i in range(0, len(a) - 512, 512))
g = min(6300 / max(1, e[len(e) * 95 // 100]), 32000 / max(1, max(map(abs, a))))
with wave.open(sys.argv[2], 'wb') as o: o.setparams(w.getparams()); o.writeframes(array.array('h', (int(v * g) for v in a)).tobytes())
