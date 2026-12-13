"""Windows-only visible native weather benchmark. Run each DLL in a fresh process."""
import argparse
import ctypes as ct
from pathlib import Path
import statistics
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("effect", choices=["rain", "snow", "sand", "sun"])
    parser.add_argument("--fps", type=int, choices=range(1, 31), default=15,
                        help="actual draw rate (use 5 for sun at WeatherFrameRate=15)")
    parser.add_argument("--dll", type=Path, default=Path(__file__).parent / "bin" / "koaibo_gpu.dll")
    parser.add_argument("--full", action="store_true", help="disable partial presentation")
    args = parser.parse_args()
    visual = {"rain": 1, "snow": 2, "sand": 3, "sun": 4}[args.effect]
    dll = ct.CDLL(str(args.dll.resolve()))
    dll.kw_open.restype = ct.c_void_p
    dll.kw_close.argtypes = [ct.c_void_p]
    dll.kw_draw.argtypes = [ct.c_void_p, ct.c_int, ct.c_int, ct.c_int, ct.c_int, ct.c_double]
    windows = []
    if not dll.kw_start():
        raise RuntimeError("GPU renderer unavailable")
    try:
        dll.kw_dirty(int(not args.full))
        rectangles = (ct.c_int * 32)()
        count = dll.kw_monitors(rectangles, 8)
        if not 1 <= count <= 8:
            raise RuntimeError("No usable monitor layout")
        for index in range(count):
            area = rectangles[4 * index:4 * index + 4]
            window = dll.kw_open(*area)
            if not window:
                raise RuntimeError("Cannot open weather surface")
            windows.append(window)
        # Fixed timestamps give both builds the same sequence of particles.
        # Two seconds of warm-up precede eight seconds of measured frames.
        times = []
        start = time.perf_counter()
        for frame in range(10 * args.fps):
            timestamp = frame / args.fps
            time.sleep(max(0, start + timestamp - time.perf_counter()))
            if frame == 2 * args.fps:
                cpu = time.process_time()
                begin = time.perf_counter()
            tick = time.perf_counter()
            for window in windows:
                if not dll.kw_draw(window, visual, 0xf0b030 if visual == 4 else 0x3a6fb0, 0, 0, timestamp):
                    raise RuntimeError("Weather draw failed")
            if frame >= 2 * args.fps:
                times.append((time.perf_counter() - tick) * 1000)
        elapsed = time.perf_counter() - begin
        used = time.process_time() - cpu
        print(f"{args.effect} at {args.fps} FPS, {count} displays, {len(times) * count} draws, "
              f"{elapsed:.3f} s elapsed, {used:.3f} CPU s, {statistics.median(times):.3f} ms median per frame")
    finally:
        for window in windows:
            dll.kw_close(window)
        dll.kw_stop()


if __name__ == "__main__":
    main()
