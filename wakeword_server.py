"""Local openWakeWord worker. Uses Koaibo's mic; never opens a second audio device."""
import base64
import struct
import sys
import numpy as np

FRAME = 1280 * 2  # 80 ms, int16 mono 16 kHz


class Gate:
    def __init__(self, model, threshold, timeout):
        self.model, self.threshold, self.timeout = model, threshold, timeout
        self.reset()

    def reset(self):
        self.model.reset()
        self.active = False
        self.audio = bytearray()
        self.silence = self.voiced = 0
        self.ambient = 60

    def step(self, frame):
        samples = np.frombuffer(frame, dtype="<i2")
        energy = float(np.sqrt(np.mean(samples.astype(np.float32) ** 2)))
        if not self.active:
            score = max(self.model.predict(samples).values(), default=0)
            if score >= self.threshold:
                self.active = True
                return "WAKE"
            if energy < 3 * self.ambient:
                self.ambient = .96 * self.ambient + .04 * energy
            return None
        self.audio.extend(frame)
        if energy >= max(180, self.ambient * 2.5):
            self.voiced += 1
            self.silence = 0
        else:
            self.silence += 1
        duration = len(self.audio) / 32000
        if (self.voiced >= 3 and self.silence >= 9) or duration >= 12:
            result = "AUDIO " + base64.b64encode(self.audio).decode() if self.voiced >= 3 else "TIMEOUT"
            self.reset()
            return result
        if self.voiced < 3 and duration >= self.timeout:
            self.reset()
            return "TIMEOUT"
        return None


def main():
    from openwakeword.model import Model
    path, threshold, timeout = sys.argv[1:]
    model = Model(wakeword_models=[path or "hey_jarvis"], inference_framework="onnx")
    gate = Gate(model, float(threshold), float(timeout))
    print("READY", flush=True)
    pending = bytearray()
    while header := sys.stdin.buffer.read(4):
        length, = struct.unpack(">i", header)
        if length == 0:
            pending.clear()
            gate.reset()
            continue
        if not 0 < length <= 65536:
            raise ValueError("Invalid frame length")
        pending.extend(sys.stdin.buffer.read(length))
        while len(pending) >= FRAME:
            event = gate.step(pending[:FRAME])
            del pending[:FRAME]
            if event:
                print(event, flush=True)


if __name__ == "__main__":
    main()
