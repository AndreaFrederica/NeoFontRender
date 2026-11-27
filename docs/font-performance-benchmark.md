# Font rendering benchmark

Use the client with the same world, resolution, GUI scale, font settings, and camera for each
run. Enable the optional counters with the JVM argument `-Dnfr.fontPerfStats=true`.

Run the render-thread comparison in game:

```text
/neofontrender benchmark draw 1000
```

The command renders the same prepared text through three temporary submission modes:

- `off`: NFR's legacy per-glyph submission.
- `force`: NFR batching without the automatic safety gate, for isolating batch and Actinium cost.
- `auto`: the production policy. It batches only a simple run with at least 64 glyphs (override
  with `-Dnfr.glyphBatchingMinGlyphs=N`); short runs and runs with rotation, translation,
  clipping, glitch siblings, glow, or decorations stay per glyph.

The result reports total time, microseconds per draw, batch flushes, glyph draws, and SDF draws.
Repeat each mode at least three times after one warm-up run. Compare medians from the same client
session; GPU driver shader compilation and texture cache warm-up can dominate the first run.

The settings screen exposes `Batch CPU storage` with three choices: `adaptive` starts at 256
vertices and grows geometrically, `exact` allocates from the prepared glyph count, and `fixed`
reproduces the old 65536-vertex allocation. The benchmark runs `force/adaptive`, `force/exact`,
and `force/fixed` so the allocation strategy can be compared independently of the auto safety
policy. `off` and `auto` use the configured storage mode.

For an unattended Cleanroom run, pass `-Dnfr.autoDrawBenchmark=2000` together with
`-Dnfr.fontPerfStats=true`. The benchmark waits for the AWT backend to finish loading, writes the
same result to the client log, and unregisters its tick hook after one run.

For a call-stack profile, start Spark immediately before the benchmark and stop it afterward:

```text
/spark profiler start --timeout 60
/neofontrender benchmark draw 2000
/spark profiler stop
```

The important stacks are `TextRunBatcher.flush`, `BakedGlyph.renderClipped`, and
`CosmicSdfPipeline.drawRegion`. The NFR counters are complementary to Spark: counters show how
many submissions and vertices were produced, while Spark shows where the CPU time was spent.

On an Intel Iris Xe dev-client, a 2,000-draw/24-glyph run measured `off/adaptive` at 99.89 ms
(49.95 us/draw), `force/adaptive` at 40.94 ms (20.47 us/draw), `force/exact` at 33.66 ms
(16.83 us/draw), and `force/fixed` at 528.95 ms (264.48 us/draw). The fixed result reproduces
the allocation-heavy behavior. Exact was faster than adaptive for this prepared result because it
avoids growth copies; adaptive remains the safer default for unknown or changing workloads. The
`auto` run correctly selected legacy for this short text (48,000 glyph draws); its timing was
perturbed by running immediately after the fixed allocation stress, so compare it in a separate
warm client session. The exact numbers vary with JIT warm-up and driver state, so compare repeated
medians.

Actinium's `BufferBuilderStreamingDrawer` still flushes once per `TextRenderResult.draw`; it does
not merge separate calls. Each flush performs a ByteBuffer duplicate/limit, persistent upload,
VAO/VBO selection and binding, `drawArrays`, and state restoration. A per-result batch therefore
cannot amortize those fixed operations across calls. The current policy keeps short and
effect-heavy runs on the legacy path; a future cross-result batch scope must preserve texture,
shader, clip, blend, and visual-order boundaries.

The batcher's temporary CPU storage is sized from 8 KiB initially and grows only for long runs in
`adaptive` mode. `exact` uses the prepared glyph count to avoid growth copies when the result is
known in advance. `fixed` is retained only as a diagnostic baseline: its 2 MiB allocation per
draw accounted for about 4 GiB of temporary arrays in a 2,000-draw short-text run.

When comparing Actinium itself, keep NFR in `auto` mode and run once with Actinium's streaming
drawer enabled and once with it disabled before launching the client. The Actinium drawer's
runtime switch is read during class initialization, so changing it requires a client restart.
