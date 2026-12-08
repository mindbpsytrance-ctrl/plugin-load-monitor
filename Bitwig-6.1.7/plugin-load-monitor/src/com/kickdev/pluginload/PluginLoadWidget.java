package com.kickdev.pluginload;

import java.util.List;

import bitwig.obf.dmO; // a callback before each display frame
import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dpM; // a display frame
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.drd; // a subscription to the display frames
import bitwig.obf.drv; // told when the UI scale around a widget changes
import bitwig.obf.duG; // a window
import bitwig.obf.dve; // a widget
import bitwig.obf.iok; // a colour
import com.bitwig.base.geom.bev; // a widget size (layout units)
import com.bitwig.graphics.Hpk; // a font
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * The per-plugin list at the bottom of the DSP performance popup: one row per plugin (and one for
 * Bitwig's own engine), with a bar for its real-time DSP load, the peak of the last 10 s and its
 * total CPU use (DSP + GUI + workers), each in percent of one CPU core.
 */
final class PluginLoadWidget extends dve implements drv {
    static final int MAX_ROWS = 12;
    private static final long PAD = 8, ROW = 18, HEADER = 22;

    private static final iok GREEN = new iok(0.36F, 0.80F, 0.45F);
    private static final iok ORANGE = new iok(1.00F, 0.66F, 0.22F);
    private static final iok RED = new iok(1.00F, 0.33F, 0.30F);
    private static final iok ENGINE = new iok(0.33F, 0.70F, 1.00F);
    // Bitwig's own text colour for this widget is dark on the popup's dark background: use a light one.
    private static final iok TEXT = new iok(0.93F, 0.93F, 0.93F);

    private drd frames;
    private boolean subscribing;
    private long paintedVersion = -1;

    private PluginLoadWidget() {
    }

    static PluginLoadWidget create() {
        PluginLoadWidget widget = new PluginLoadWidget();
        widget.J_();
        ProcSampler.want();
        return widget;
    }

    // ---------- Size: full width, a fixed number of rows ----------

    @Override
    public bev iJ_() {
        return new bev(560, PAD + HEADER + ROW * (MAX_ROWS + 1) + PAD);
    }

    @Override
    public bev mN_() {
        return new bev(0, PAD + HEADER + ROW * (MAX_ROWS + 1) + PAD);
    }

    @Override
    public bev nl_() {
        return new bev(Long.MAX_VALUE, PAD + HEADER + ROW * (MAX_ROWS + 1) + PAD);
    }

    @Override
    public dve MJ() {
        return this;
    }

    @Override
    public dns UZr() {
        return this;
    }

    // ---------- Display frames: repaint when a new sample arrives ----------

    private final dmO tick = new dmO() {
        @Override
        public void aboutToPaint(dpM frame) {
            try {
                if (!ZTl()) {
                    stopFrames();
                    return;
                }
                ProcSampler.want();
                if (ProcSampler.latest.version != paintedVersion) jbi();
            } catch (Throwable failure) {
                stopFrames();
                PluginLoadHooks.MOD.log("plugin load display stopped", failure);
            }
        }
    };

    private void startFrames() {
        if (frames != null || subscribing) return;
        subscribing = true;
        dpN.TVZ().asyncExec(() -> {
            subscribing = false;
            if (frames == null && ZTl()) frames = drd.cfM(tick, this);
        });
    }

    private void stopFrames() {
        if (frames != null) {
            frames.cfM();
            frames = null;
        }
    }

    @Override
    public void iA_() {
        stopFrames();
        super.iA_();
    }

    @Override
    public void cfM(duG window) {
        jbi();
    }

    // ---------- Painting ----------

    private double u(long units) {
        return eLY(units);
    }

    @Override
    public void cfM(SYo g) {
        startFrames();
        try {
            paint(g);
        } catch (Throwable failure) {
            PluginLoadHooks.MOD.log("plugin load paint failed", failure);
        }
    }

    private void paint(SYo g) {
        ProcSampler.Snapshot snap = ProcSampler.latest;
        paintedVersion = snap.version;

        Hpk font = kK_().cfM(MrC(), this);
        iok text = TEXT;
        double ascent = font.cfM().cfM();
        double w = Sxo();

        g.qoU();
        g.cfM(font);

        double left = u(PAD + 8), right = w - u(PAD + 8);
        double colTotal = right;                   // right-aligned columns
        double colPeak = colTotal - u(70);
        double colDsp = colPeak - u(70);
        double nameRight = left + Math.min(u(240), (colDsp - u(70) - left) * 0.45);
        double barLeft = nameRight + u(10), barRight = colDsp - u(62);

        // separator from Bitwig's own stats above
        g.MRY(u(PAD), u(2), w - 2 * u(PAD), Math.max(1, u(1)));
        g.Hnt(text.cfM(0.12F));
        g.wGc();

        double y = u(PAD) + u(HEADER) / 2 + ascent / 2 - 1;
        g.cfM(left, y, "Charge par plugin", text.cfM(0.85F));
        String sub = "DSP temps réel, % d'un cœur";
        if (barRight - barLeft > font.cfM(sub).IwV()) g.cfM(barLeft, y, sub, text.cfM(0.55F));
        rightText(g, font, colDsp, y, "DSP", text.cfM(0.72F));
        rightText(g, font, colPeak, y, "pic 10 s", text.cfM(0.72F));
        rightText(g, font, colTotal, y, "total", text.cfM(0.72F));

        double rowTop = u(PAD) + u(HEADER);
        List<ProcSampler.Row> plugins = snap.plugins;
        if (snap.version == 0) {
            g.cfM(left, rowTop + u(ROW) / 2 + ascent / 2 - 1, "mesure en cours…", text.cfM(0.6F));
            g.ucQ();
            return;
        }
        // MAX_ROWS rows under the engine's; when there are more plugins, the last row counts the rest
        int shown = plugins.size() <= MAX_ROWS ? plugins.size() : MAX_ROWS - 1;
        if (snap.engine != null) {
            paintRow(g, font, text, snap.engine, true, rowTop, ascent, left, nameRight, barLeft, barRight, colDsp, colPeak, colTotal);
            rowTop += u(ROW);
        }
        for (int i = 0; i < shown; i++) {
            paintRow(g, font, text, plugins.get(i), false, rowTop, ascent, left, nameRight, barLeft, barRight, colDsp, colPeak, colTotal);
            rowTop += u(ROW);
        }
        if (plugins.isEmpty()) {
            g.cfM(left, rowTop + u(ROW) / 2 + ascent / 2 - 1,
                  "aucun plugin (VST/CLAP) dans ce projet", text.cfM(0.6F));
        } else if (plugins.size() > shown) {
            double rest = 0;
            for (int i = shown; i < plugins.size(); i++) rest += plugins.get(i).dsp;
            String more = "+ " + (plugins.size() - shown) + " autres plugins (" + pct(rest) + " DSP au total)";
            g.cfM(left, rowTop + u(ROW) / 2 + ascent / 2 - 1, more, text.cfM(0.6F));
        }
        g.ucQ();
    }

    private void paintRow(SYo g, Hpk font, iok text, ProcSampler.Row row, boolean engine, double top,
                          double ascent, double left, double nameRight, double barLeft, double barRight,
                          double colDsp, double colPeak, double colTotal) {
        double h = u(ROW);
        double baseline = top + h / 2 + ascent / 2 - 1;

        // name (cut to its column) and instance
        String detail = row.detail;
        double detailW = detail.isEmpty() ? 0 : font.cfM(detail).IwV() + u(6);
        if (engine) detailW = 0; // the engine's detail goes after the bar's label
        String name = fit(font, row.name, nameRight - left - detailW);
        g.cfM(left, baseline, name, text.cfM(engine ? 0.75F : 0.9F));
        if (!engine && !detail.isEmpty()) {
            g.cfM(left + font.cfM(name).IwV() + u(6), baseline, detail, text.cfM(0.5F));
        }

        // bar: DSP load, 0..100 % of one core; a tick at the peak
        double barH = Math.max(2, h * 0.45);
        double barTop = top + (h - barH) / 2;
        double bw = Math.max(0, barRight - barLeft);
        if (bw > 0) {
            g.MRY(barLeft, barTop, bw, barH);
            g.Hnt(text.cfM(0.06F));
            g.wGc();
            iok colour = engine ? ENGINE : colour(row.dsp);
            double fill = bw * Math.min(1, row.dsp / 100.0);
            if (fill > 0.5) {
                g.MRY(barLeft, barTop, fill, barH);
                g.Hnt(colour.cfM(0.85F));
                g.wGc();
            }
            double peakX = barLeft + bw * Math.min(1, row.peak / 100.0);
            g.MRY(Math.max(barLeft, peakX - u(1)), barTop - u(2), Math.max(1, u(2)), barH + u(4));
            g.Hnt(colour(row.peak).cfM(0.9F));
            g.wGc();
            if (engine && bw > font.cfM(detail).IwV() + fill + u(12)) {
                g.cfM(barLeft + fill + u(6), baseline, detail, text.cfM(0.5F));
            }
        }

        rightText(g, font, colDsp, baseline, pct(row.dsp), engine ? text.cfM(0.8F) : colourText(row.dsp, text));
        rightText(g, font, colPeak, baseline, pct(row.peak), text.cfM(0.72F));
        rightText(g, font, colTotal, baseline, pct(row.total), text.cfM(0.72F));
    }

    private static iok colour(double load) {
        return load < 25 ? GREEN : load < 60 ? ORANGE : RED;
    }

    private static iok colourText(double load, iok text) {
        return load < 25 ? text.cfM(0.9F) : colour(load);
    }

    private static String pct(double v) {
        return v >= 99.95 ? String.format("%.0f %%", v) : String.format("%.1f %%", v);
    }

    private static void rightText(SYo g, Hpk font, double right, double baseline, String s, iok colour) {
        if (s.isEmpty()) return;
        g.cfM(right - font.cfM(s).IwV(), baseline, s, colour);
    }

    private static String fit(Hpk font, String s, double width) {
        if (width <= 0) return "";
        if (font.cfM(s).IwV() <= width) return s;
        // the longest prefix that fits with "…": binary search (a few measures, not one per char)
        String ell = "…";
        int lo = 0, hi = s.length() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (font.cfM(s.substring(0, mid) + ell).IwV() <= width) lo = mid;
            else hi = mid - 1;
        }
        return lo == 0 ? "" : s.substring(0, lo) + ell;
    }
}
