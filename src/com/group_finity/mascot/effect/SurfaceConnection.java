package com.group_finity.mascot.effect;

import java.io.*;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Multiplex one outstanding frame per window. No process or pipe waits on the EDT. */
public final class SurfaceConnection implements AutoCloseable {
    private static final ScheduledThreadPoolExecutor WATCH = new ScheduledThreadPoolExecutor(1, task -> {
        Thread t = new Thread(task, "SurfaceWatch");
        t.setDaemon(true);
        return t;
    });
    static { WATCH.setRemoveOnCancelPolicy(true); }
    private static final AtomicInteger IDS = new AtomicInteger();
    private static final Object START = new Object();
    private static Broker shared;
    private static boolean legacy;
    private final Broker broker;
    private final int id;
    private final Consumer<String> pointer;
    private final Semaphore replies = new Semaphore(0);
    private volatile boolean closed;

    private static final class Broker {
        final Process process;
        final DataOutputStream out;
        final ConcurrentMap<Integer, SurfaceConnection> channels = new ConcurrentHashMap<>();
        final boolean pooled;
        Broker(boolean pooled, boolean overlay) throws Exception {
            this.pooled = pooled;
            var jar = Path.of(SurfaceConnection.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            var builder = new ProcessBuilder("/usr/bin/python3", "-I", jar.resolveSibling("surface.py").toString());
            if (pooled) builder.environment().put("KOAIBO_SURFACE_POOL", "1");
            else if (overlay) builder.command().add("--overlay");
            process = builder.redirectError(ProcessBuilder.Redirect.INHERIT).start();
            out = new DataOutputStream(process.getOutputStream());
            var input = process.inputReader();
            if (pooled) {
                var timeout = deadline(8);
                try {
                    String mode = input.readLine();
                    if ("legacy".equals(mode)) legacy = true;
                    if (!"shared".equals(mode)) throw new IOException("Renderer handshake: " + mode);
                } catch (IOException failure) {
                    kill();
                    throw failure;
                } finally { timeout.cancel(false); }
            }
            Thread reader = new Thread(() -> {
                try (input) {
                    for (String line; (line = input.readLine()) != null;) {
                        int space = pooled ? line.indexOf(' ') : -1;
                        int key = pooled ? Integer.parseInt(line.substring(0, space)) : 0;
                        var channel = channels.get(key);
                        if (channel == null || channel.closed) continue;
                        String event = line.substring(space + 1);
                        if ("1".equals(event)) channel.replies.release();
                        else if (event.startsWith("P ") && channel.pointer != null) channel.pointer.accept(event);
                        else if ("0".equals(event)) {
                            channel.closed = true;
                            channel.replies.release();
                        }
                    }
                } catch (IOException | RuntimeException ignored) {
                    // EOF, a malformed response or a broken helper invalidates this stream.
                } finally {
                    kill();
                    channels.values().forEach(c -> c.replies.release());
                }
            }, "SurfaceReplies");
            reader.setDaemon(true);
            reader.start();
        }

        void kill() { process.toHandle().destroyForcibly(); }
        ScheduledFuture<?> deadline(int seconds) {
            // Process.destroy can itself wait on a blocked pipe. Signal via its handle.
            return WATCH.schedule(this::kill, seconds, TimeUnit.SECONDS);
        }
        synchronized void send(int id, int x, int y, int w, int h, byte[] data) throws IOException {
            var timeout = deadline(4);
            try {
                if (pooled) out.writeInt(id);
                out.writeInt(x); out.writeInt(y); out.writeInt(w); out.writeInt(h);
                if (data != null) out.write(data, 0, (w < 0 ? -w-1 : w)*h*4);
                out.flush();
            } catch (IOException e) {
                kill();
                throw e;
            } finally { timeout.cancel(false); }
        }
    }

    public SurfaceConnection(Consumer<String> pointer) throws Exception {
        this.pointer = pointer;
        synchronized (START) {
            if (!legacy && (shared == null || !shared.process.isAlive())) {
                try { shared = new Broker(true, false); }
                catch (IOException e) { if (!legacy) throw e; }
            }
            broker = legacy ? new Broker(false, pointer == null) : shared;
            id = legacy ? 0 : IDS.incrementAndGet() * (pointer == null ? -1 : 1);
            broker.channels.put(id, this);
        }
    }

    public boolean alive() { return !closed && broker.process.isAlive(); }

    public void frame(int x, int y, int width, int height, byte[] pixels) throws Exception {
        if (!alive()) throw new EOFException();
        broker.send(id, x, y, width, height, pixels);
        if (!replies.tryAcquire(4, TimeUnit.SECONDS)) {
            broker.kill();
            throw new IOException("Wayland frame acknowledgment timed out");
        }
        if (!alive()) throw new EOFException();
    }

    @Override public void close() {
        synchronized (START) {
            if (!broker.channels.remove(id, this)) return;
            closed = true;
            if (broker.channels.isEmpty()) {
                broker.kill();
                if (shared == broker) shared = null;
            } else if (broker.process.isAlive()) {
                try { broker.send(id, 0, 0, 0, -1, null); }
                catch (IOException ignored) { /* helper exited */ }
            }
        }
    }
}