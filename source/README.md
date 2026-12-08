# DSP Popup: Per-Plugin Load

Adds a list to Bitwig's DSP performance popup (click the DSP meter), under the Deadline / Load /
Period jitter row: one line per plugin, like Studio One's Performance Monitor.

| Column | Meaning |
|---|---|
| bar, **DSP** | CPU time of the plugin's real-time audio threads, in % of one CPU core (smoothed). The tick on the bar is the peak. |
| **pic 10 s** | the 10 s peak (the label is French): highest DSP value of the last 10 seconds |
| **total** | every thread of the plugin: DSP, GUI, workers. A plugin whose window is open can be high here and low in DSP. |

The first line, **Bitwig**, is the audio engine itself: Bitwig's native devices, the mixer and the
Grid. The list is sorted by DSP load. 12 lines are shown; beyond that the last line sums the rest.

How it measures: Bitwig runs each plugin in its own `BitwigPluginHost` process (plugin hosting
"Individually", or "By plugin"), and yabridge adds a `yabridge-host` process per Windows plugin.
The mod reads their threads' CPU time from `/proc` twice a second, only while the popup is open.
With plugin hosting "Together" or "Within Bitwig", plugins share a process and can't be told apart.
