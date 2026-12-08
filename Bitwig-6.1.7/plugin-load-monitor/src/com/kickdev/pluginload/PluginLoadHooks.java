package com.kickdev.pluginload;

import bitwig.obf.aEW; // the DSP performance popup (graph + Block / Samplerate / Deadline / Load ... row)
import bitwig.obf.dWb; // a stack of widgets (the popup's content)
import bitwig.obf.dve; // a widget
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;

/**
 * Adds the per-plugin load list under the stats row of Bitwig's DSP performance popup.
 *
 * aEW.MRY(cVw) builds the popup: a vertical stack, to which it adds the graph (1st add) and the
 * row of stats (2nd add). The hook replaces that 2nd add: it adds the row, then the list.
 */
public final class PluginLoadHooks {
    static final Bml.Mod MOD = Bml.mod("plugin-load-monitor");

    private PluginLoadHooks() {
    }

    @Hook(target = aEW.class, method = "MRY", at = At.REPLACE_CALL,
          callOwner = dWb.class, call = "HL(Ldve;)V", occurrence = 2)
    public static void addStatsRowThenPlugins(dWb content, dve statsRow) {
        content.HL(statsRow);
        try {
            content.HL(PluginLoadWidget.create());
        } catch (Throwable failure) {
            MOD.log("could not add the plugin list to the DSP popup", failure);
        }
    }
}
