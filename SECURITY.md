# Security

## Reporting a problem

If you find a security problem in DSP Popup: Per-Plugin Load (the mod, its sources or the build script in `source/`), please report it privately: open the repository's **Security** tab and click **Report a vulnerability**. Please do not open a public issue for it.

Say what you found, which version (release or commit) it affects and how to reproduce it. You will get an answer as soon as possible; the mod is maintained by one person in their spare time.

## Supported versions

Only the latest release gets fixes.

## Checking the build

You can rebuild the mod from `source/` (see the README). The result has the same classes as the mod in `Bitwig-6.1.7`; `src/` inside the mod folder is the source it was built from.

## What the mod can do

Like every Patchbay mod, DSP Popup: Per-Plugin Load is Java code that runs inside Bitwig Studio's process, with the same rights as Bitwig. Install it only from this repository. In its code:

- It only reads: the `/proc` entries of your own machine (the command line of each process, to find Bitwig's audio engine, its plugin hosts and yabridge's hosts; and, for those, each thread's CPU time). It keeps in memory only what it shows in the popup, namely the plugin names taken from the plugin hosts' command lines and the load figures.
- It does not use the network, does not write files (it has no settings) and does not start other programs.
- It works only while the DSP popup is open: one low-priority background thread, sampling twice a second, which stops by itself 3 seconds after the popup closes.
- Its hook catches its own errors, so a failure leaves the popup as Bitwig made it.
