import base64
import unittest
from wakeword_server import Gate, FRAME


class Detector:
    def reset(self):
        self.hit = False

    def predict(self, samples):
        return {"model": 0.9 if self.hit else 0}


class WakeTest(unittest.TestCase):
    silence = bytes(FRAME)
    speech = b"\xff\x08" * (FRAME // 2)

    def setUp(self):
        self.detector = Detector()
        self.gate = Gate(self.detector, .5, 2)

    def trigger(self):
        self.detector.hit = True
        self.assertEqual(self.gate.step(self.speech), "WAKE")

    def test_single_command_without_preroll(self):
        for _ in range(20):
            self.assertIsNone(self.gate.step(self.speech))
        self.trigger()
        events = [self.gate.step(b) for b in [self.speech]*6 + [self.silence]*16]
        events = list(filter(None, events))
        self.assertEqual(len(events), 1)
        self.assertEqual(base64.b64decode(events[0].split()[1]), self.speech*6 + self.silence*9)

    def test_timeout_and_playback_reset(self):
        self.trigger()
        self.assertEqual(list(filter(None, (self.gate.step(self.silence) for _ in range(35)))), ["TIMEOUT"])
        self.trigger()
        self.gate.reset()
        self.assertFalse(self.gate.active)
        self.assertIsNone(self.gate.step(self.speech))
