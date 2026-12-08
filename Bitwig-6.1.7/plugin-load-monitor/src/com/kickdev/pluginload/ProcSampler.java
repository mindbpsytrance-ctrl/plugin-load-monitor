package com.kickdev.pluginload;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Measures the CPU load of each plugin from Linux's /proc.
 *
 * Bitwig hosts each plugin in its own BitwigPluginHost process (child of the audio engine); a
 * Windows plugin bridged by yabridge also has a yabridge-host process whose last argument is that
 * plugin host's PID. "DSP" is the CPU time of the real-time threads (SCHED_FIFO / SCHED_RR) of
 * those processes, "total" adds every other thread (the plugin's GUI, its workers). Both are in
 * percent of one CPU core.
 *
 * A daemon thread samples every 500 ms while someone asks for it (want()), and stops by itself
 * 3 s after the last ask, so nothing runs while the DSP popup is closed.
 */
final class ProcSampler {
    private ProcSampler() {
    }

    static final class Row {
        final String name;
        final String detail;
        final double dsp, peak, total;

        Row(String name, String detail, double dsp, double peak, double total) {
            this.name = name;
            this.detail = detail;
            this.dsp = dsp;
            this.peak = peak;
            this.total = total;
        }
    }

    static final class Snapshot {
        final Row engine;        // Bitwig's audio engine (its own devices), or null
        final List<Row> plugins; // heaviest DSP first
        final long version;

        Snapshot(Row engine, List<Row> plugins, long version) {
            this.engine = engine;
            this.plugins = plugins;
            this.version = version;
        }
    }

    static volatile Snapshot latest = new Snapshot(null, List.of(), 0);

    private static final long PERIOD_MS = 500;
    private static final long IDLE_STOP_NS = 3_000_000_000L;
    private static final int PEAK_SAMPLES = 20; // 10 s
    private static final long NANOS_PER_TICK = 10_000_000L; // USER_HZ = 100 on Linux
    private static final double SMOOTH = 0.5;
    private static final int MAX_NAME = 80;
    private static final int RECLASSIFY_EVERY = 10;
    private static long samples;

    private static volatile long lastWanted;
    private static volatile Thread thread;

    /** Keeps the sampler running for a few more seconds. Any thread. */
    static void want() {
        lastWanted = System.nanoTime();
        if (thread != null) return; // running: no lock on the UI thread's every frame
        synchronized (ProcSampler.class) {
            if (thread != null) return;
            thread = new Thread(ProcSampler::run, "plugin-load-monitor");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            thread.start();
        }
    }

    // ---------- state of the sampling thread ----------

    /** One row (the engine, or one plugin with its bridge): smoothed values and recent history. */
    private static final class Track {
        String name = "", detail = "";
        double dsp = -1, total;
        final double[] history = new double[PEAK_SAMPLES];
        int filled, next;
    }

    /** What a process is, read once from its command line (a PID's command line doesn't change). */
    private static final class Kind {
        static final Kind OTHER = new Kind(0, null, -1);
        final int type; // 0 other, 1 audio engine, 2 plugin host, 3 yabridge bridge
        final String[] cmd;
        final long host; // a bridge's plugin host
        long parent = Long.MIN_VALUE; // an engine's parent, read when needed

        Kind(int type, String[] cmd, long host) {
            this.type = type;
            this.cmd = cmd;
            this.host = host;
        }
    }

    private static final Map<Long, Kind> kinds = new HashMap<>(); // pid -> kind, for live PIDs only
    private static final Map<Long, Long> lastThreadTicks = new HashMap<>(); // tid -> CPU time, ns
    private static final Map<Long, Track> tracks = new HashMap<>();
    private static long lastSampleNs;
    private static long version;

    private static void run() {
        try {
            while (System.nanoTime() - lastWanted < IDLE_STOP_NS) {
                try {
                    sample();
                } catch (Throwable failure) {
                    PluginLoadHooks.MOD.log("plugin load sampling failed", failure);
                }
                Thread.sleep(PERIOD_MS);
            }
        } catch (InterruptedException ignored) {
        } finally {
            boolean again;
            synchronized (ProcSampler.class) {
                thread = null;
                lastThreadTicks.clear();
                tracks.clear();
                kinds.clear();
                lastSampleNs = 0;
                again = System.nanoTime() - lastWanted < IDLE_STOP_NS; // asked again while stopping
            }
            if (again) want();
        }
    }

    private static void sample() throws IOException {
        long now = System.nanoTime();
        double elapsed = lastSampleNs == 0 ? 0 : (now - lastSampleNs) / 1e9;
        lastSampleNs = now;

        long self = ProcessHandle.current().pid();
        long engine = -1;
        Map<Long, String[]> hostCommands = new HashMap<>(); // plugin host pid -> cmdline
        Map<Long, Long> bridges = new HashMap<>();          // yabridge pid -> plugin host pid

        java.util.Set<Long> alive = new java.util.HashSet<>();
        try (DirectoryStream<Path> procs = Files.newDirectoryStream(Path.of("/proc"))) {
            for (Path p : procs) {
                long pid = number(p.getFileName().toString());
                if (pid < 0) continue;
                alive.add(pid);
                Kind kind = kinds.get(pid);
                if (kind == null) {
                    kind = classify(pid);
                    kinds.put(pid, kind);
                }
                if (kind.type == 0) continue;
                if (kind.type == 1) {
                    if (kind.parent == Long.MIN_VALUE) kind.parent = parent(pid);
                    if (engine < 0 || kind.parent == self) engine = pid;
                } else if (kind.type == 2) {
                    hostCommands.put(pid, kind.cmd);
                } else {
                    bridges.put(pid, kind.host);
                }
            }
        }
        kinds.keySet().retainAll(alive); // a PID that comes back later is a new process
        // and every 5 s, everything is read again: a process caught between its fork and its exec
        // showed its parent's command line, a kernel thread or a zombie none
        if (++samples % RECLASSIFY_EVERY == 0) kinds.clear();

        // raw use per row in this sample, ns: {realtime threads, all threads}
        Map<Long, long[]> use = new HashMap<>();
        Map<Long, Long> ticks = new HashMap<>();
        if (engine >= 0) {
            name(engine, "Bitwig", "moteur + devices natifs");
            account(engine, engine, use, ticks);
        }
        for (Map.Entry<Long, String[]> e : hostCommands.entrySet()) {
            String[] cmd = e.getValue();
            // only the plugin hosts of this Bitwig's engine: their 4th argument is "<engine pid>-<n>"
            if (engine >= 0 && cmd.length > 3 && !cmd[3].startsWith(engine + "-")) continue;
            String[] nm = prettify(cmd[2]);
            name(e.getKey(), nm[0], nm[1]);
            account(e.getKey(), e.getKey(), use, ticks);
        }
        for (Map.Entry<Long, Long> b : bridges.entrySet()) {
            if (use.containsKey(b.getValue())) account(b.getKey(), b.getValue(), use, ticks);
        }
        lastThreadTicks.clear();
        lastThreadTicks.putAll(ticks);
        tracks.keySet().retainAll(use.keySet());
        if (elapsed <= 0) return; // first sample: only the baseline

        Row engineRow = null;
        List<Row> plugins = new ArrayList<>();
        for (Map.Entry<Long, long[]> e : use.entrySet()) {
            Track t = tracks.get(e.getKey());
            double dsp = 100.0 * e.getValue()[0] / 1e9 / elapsed;
            double total = 100.0 * e.getValue()[1] / 1e9 / elapsed;
            if (t.dsp < 0) {
                t.dsp = dsp;
                t.total = total;
            } else {
                t.dsp += SMOOTH * (dsp - t.dsp);
                t.total += SMOOTH * (total - t.total);
            }
            t.history[t.next] = dsp;
            t.next = (t.next + 1) % PEAK_SAMPLES;
            t.filled = Math.min(PEAK_SAMPLES, t.filled + 1);
            double peak = 0;
            for (int i = 0; i < t.filled; i++) peak = Math.max(peak, t.history[i]);
            Row row = new Row(t.name, t.detail, t.dsp, peak, t.total);
            if (e.getKey() == engine) engineRow = row;
            else plugins.add(row);
        }
        plugins.sort((a, b) -> Double.compare(b.dsp, a.dsp));
        latest = new Snapshot(engineRow, List.copyOf(plugins), ++version);
    }

    private static void name(long owner, String name, String detail) {
        Track t = tracks.computeIfAbsent(owner, k -> new Track());
        t.name = name;
        t.detail = detail;
    }

    /** Adds process pid's CPU use since the last sample to owner's row. */
    private static void account(long pid, long owner, Map<Long, long[]> use, Map<Long, Long> ticks) {
        long[] sum = use.computeIfAbsent(owner, k -> new long[2]);
        tracks.computeIfAbsent(owner, k -> new Track());
        try (DirectoryStream<Path> tasks = Files.newDirectoryStream(Path.of("/proc", Long.toString(pid), "task"))) {
            for (Path task : tasks) {
                long tid = number(task.getFileName().toString());
                if (tid < 0) continue;
                String stat;
                try {
                    stat = Files.readString(task.resolve("stat"), StandardCharsets.ISO_8859_1);
                } catch (IOException gone) {
                    continue;
                }
                int close = stat.lastIndexOf(')');
                if (close < 0 || close + 2 > stat.length()) continue;
                String[] f = stat.substring(close + 2).trim().split(" ");
                if (f.length < 39) continue;
                boolean realtime = !"0".equals(f[38]); // scheduling policy
                long used = runNanos(task);            // CPU time in ns, from schedstat
                if (used < 0) used = (Long.parseLong(f[11]) + Long.parseLong(f[12])) * NANOS_PER_TICK; // utime + stime
                Long previous = lastThreadTicks.get(tid);
                long delta = previous == null ? 0 : Math.max(0, used - previous);
                ticks.put(tid, used);
                sum[1] += delta;
                if (realtime) sum[0] += delta;
            }
        } catch (IOException | RuntimeException gone) {
            // the process ended while we read it
        }
    }

    // ---------- /proc helpers ----------

    /** The kind of process pid is (OTHER when its command line can't be read). */
    private static Kind classify(long pid) {
        String[] cmd = cmdline(pid);
        if (cmd == null || cmd.length == 0) return Kind.OTHER;
        String exe = cmd[0];
        if (exe.contains("BitwigAudioEngine")) return new Kind(1, null, -1);
        if (exe.contains("BitwigPluginHost") && cmd.length > 2 && "host".equals(cmd[1])) return new Kind(2, cmd, -1);
        if (exe.contains("yabridge-host")) {
            long host = number(cmd[cmd.length - 1].trim());
            if (host >= 0) return new Kind(3, null, host);
        }
        return Kind.OTHER;
    }

    /** A thread's time on CPU in ns (first field of schedstat), or -1 without schedstat. */
    private static long runNanos(Path task) {
        try {
            String s = Files.readString(task.resolve("schedstat"), StandardCharsets.ISO_8859_1).trim();
            int space = s.indexOf(' ');
            return Long.parseLong(space < 0 ? s : s.substring(0, space));
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    private static long number(String s) {
        if (s.isEmpty()) return -1;
        for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return -1;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String[] cmdline(long pid) {
        try {
            byte[] raw = Files.readAllBytes(Path.of("/proc", Long.toString(pid), "cmdline"));
            if (raw.length == 0) return null;
            int end = raw.length;
            while (end > 0 && raw[end - 1] == 0) end--;
            return new String(raw, 0, end, StandardCharsets.UTF_8).split("\0");
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static long parent(long pid) {
        try {
            String stat = Files.readString(Path.of("/proc", Long.toString(pid), "stat"), StandardCharsets.ISO_8859_1);
            String[] f = stat.substring(stat.lastIndexOf(')') + 2).split(" ");
            return Long.parseLong(f[1]);
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    /**
     * "VCV-VCV-Rack-2-1" -> {"VCV Rack 2", "#1"}: Bitwig names a plugin host
     * "<vendor>-<plugin>-<instance>" with spaces as dashes.
     */
    static String[] prettify(String id) {
        // another process's command line: keep it short and printable before it reaches the screen
        StringBuilder clean = new StringBuilder(Math.min(id.length(), MAX_NAME));
        for (int i = 0; i < id.length() && clean.length() < MAX_NAME; i++) {
            char c = id.charAt(i);
            clean.append(Character.isISOControl(c) || Character.getType(c) == Character.FORMAT ? ' ' : c);
        }
        id = clean.toString();
        String instance = "";
        int dash = id.lastIndexOf('-');
        if (dash > 0 && number(id.substring(dash + 1)) >= 0) {
            instance = "#" + id.substring(dash + 1);
            id = id.substring(0, dash);
        }
        String[] words = id.split("-");
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i == 0 && words.length > 1 && words[0].equalsIgnoreCase(words[1])) continue; // "VCV VCV Rack"
            if (words[i].isEmpty()) continue;
            if (name.length() > 0) name.append(' ');
            name.append(words[i]);
        }
        return new String[] {name.toString(), instance};
    }
}
