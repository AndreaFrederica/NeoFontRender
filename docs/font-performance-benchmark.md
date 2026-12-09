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

With Actinium beta 0.1.0, AWT batches can pass packed vertices directly to the streaming drawer.
The benchmark's `Actinium direct` field counts these submissions. Builds without the direct
entry point, a disabled streaming drawer, and active draw capture use the Tessellator path.

For a Cleanroom development launch, put the Actinium release jar in `run/client/mods`.
Gradle reads the jar's access transformer and maps its members to the MCP names used by
the development client. When launching with a custom game directory, pass its mods directory
as `-Pcleanroom_dev_mods_dir=<path>`.

To compare the two submission paths in an automated client run, select the AWT (`sfr`) renderer,
install Actinium with streaming enabled, and launch with `-Dnfr.pipelineBenchmark=2000` and
`-Dnfr.fontPerfStats=true`. The client checks that both paths draw identical non-empty pixels
to an offscreen framebuffer, warms up both paths, then alternates their order across eight pairs
of samples for each text length. The `[Pipeline benchmark]` lines report microseconds per draw.
`cpu_us` measures submission and `completed_us` includes waiting for GPU completion with
`glFinish`. The client exits automatically after writing the results to its log.

The batcher's temporary CPU storage is sized from 8 KiB initially and grows only for long runs in
`adaptive` mode. `exact` uses the prepared glyph count to avoid growth copies when the result is
known in advance. `fixed` is retained only as a diagnostic baseline: its 2 MiB allocation per
draw accounted for about 4 GiB of temporary arrays in a 2,000-draw short-text run.

When comparing Actinium itself, keep NFR in `auto` mode and run once with Actinium's streaming
drawer enabled and once with it disabled before launching the client. The Actinium drawer's
runtime switch is read during class initialization, so changing it requires a client restart.

## F3 frame rate

In the General settings, **Optimize F3 Text** enables NFR's renderer for the two debug columns.
**F3 Text Refresh Rate** controls how often those columns collect new game data. The overlay is
drawn every frame, including any lines inserted by Forge event listeners.

Point `NFR_F3_GAME_DIR` at a disposable client directory, then run from the repository root.

```powershell
$env:NFR_F3_GAME_DIR = (Resolve-Path 'run/pipeline-benchmark').Path
.\gradlew.bat -I tools/f3-benchmark/launch.gradle "-Pcleanroom_dev_mods_dir=$env:NFR_F3_GAME_DIR/mods" :runClient
```

The probe opens a stationary superflat world, disables VSync and both F3 charts, and runs the
cases in forward and reverse order. It compares F3 hidden with the original and optimized
paths for Follow Main Engine, Vanilla, Cosmic, and Compatibility. For the optimized path it samples new
text every frame, at 20 Hz, and at 5 Hz. Each case warms up for 2 seconds and records 5 seconds.
The `[F3 benchmark]` lines report whole-frame FPS and p95/p99 frame time. The `collect_ms` field
includes debug list collection and Forge listeners. The `text_ms` field measures from the end
of the Forge Text event through the draw stage.
The client exits automatically after the last case.

Set `NFR_F3_BENCHMARK_COSMIC=1` to run the Cosmic overlay with a stationary camera and
with camera movement. Each scenario compares the original overlay and the optimized
20 Hz overlay in both orders. The client writes its Java Flight Recording to
`f3-cosmic.jfr` in the game directory.

Set `NFR_F3_BENCHMARK_SUBMISSION=1` to compare the Cosmic RGBA Tessellator path
with direct Actinium submission at 20 Hz. The benchmark alternates the paths with
a stationary and a moving camera and writes `f3-cosmic-submission.jfr`.

Set `NFR_F3_BENCHMARK_RGBA_ATLAS=1` with Cosmic's RGBA renderer to compare
standalone textures with a shared RGBA page. The offscreen benchmark checks
framebuffer pixels for 48 F3-style lines and reports draw and upload timings
separately. The upload case uses prepared RGBA pixels and an allocated atlas
page. The completion timings include a GPU wait at the end of each sample.

Set `NFR_F3_ATLAS_TOGGLE=1` to compare the in-game **Cosmic RGBA texture atlas**
setting in the actual F3 overlay at 20 Hz. The `[F3 atlas toggle]` lines report
text timing, whole-frame p95, and the average number of atlas batches and quads.

Set `NFR_F3_BENCHMARK_ROWS=1` before the same launch to compare the experimental SFR row
cache and cross-row batching against the existing 20 Hz path. The camera repeats a short
trajectory for the moving cases. The `[F3 rows]` lines report per-frame individual glyph draws,
batch flushes, Actinium direct submissions, and batched vertices. `glyph_submit_ms` and
`batch_submit_ms` show CPU time inside those draw and flush paths. `text_ms` also includes
measurement, row preparation, vertex assembly, and panel backgrounds.
To try the experimental path during normal play, select SFR as the main engine, let F3 follow
that engine, enable F3 text optimization, and launch with `-Dnfr.f3RowBatching=true`.
