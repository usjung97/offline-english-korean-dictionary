"""Kokoro를 글자 대신 발음기호로 직접 돌린다(사전 화면의 발음기호를 그대로 읽게 하려고)."""
import numpy as np, onnxruntime as ort
class KokoroDirect:
    def __init__(self, model_dir, speaker=5, threads=4):
        o = ort.SessionOptions(); o.intra_op_num_threads = threads
        self.sess = ort.InferenceSession(model_dir + '/model.onnx', o, providers=['CPUExecutionProvider'])
        self.tok = {}
        for line in open(model_dir + '/tokens.txt', encoding='utf-8'):
            p = line.rstrip('\n').rsplit(' ', 1)
            if len(p) == 2: self.tok[p[0] if p[0] else ' '] = int(p[1])
        v = np.fromfile(model_dir + '/voices.bin', dtype=np.float32)
        self.voice = v.reshape(-1, 511, 256)[speaker]
        self.sample_rate = 24000
    def has(self, phonemes): return all(c in self.tok for c in phonemes)
    def generate(self, phonemes, speed=0.95):
        ids = [self.tok[c] for c in phonemes]
        style = self.voice[min(len(ids), 510)][None, :]
        out = self.sess.run(None, {'tokens': np.array([[0] + ids + [0]], dtype=np.int64), 'style': style, 'speed': np.array([speed], dtype=np.float32)})
        return out[0].reshape(-1)
