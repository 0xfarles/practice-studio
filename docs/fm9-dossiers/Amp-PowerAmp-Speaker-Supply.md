# FM9 Block Dossier: Amp — Power Amp, NFB (FW 13.00 NFB Comp), Supply, Transformer & Speaker Impedance (`AMP` / `poweramp`) — Firmware 13.00

- **Block Family:** `AMP` (`Amp`, Grid Label: `Amp`, split: `poweramp`)
- **Hardware / Firmware:** Fractal Audio FM9, Firmware `13.00` (Cygnus X-4 amp modeling engine)
- **Max Instances:** `2` (`Amp 1`, `Amp 2`), 4 Channels each (`A`–`D`)
- **Documented Controls:** `58` authoritative FW 13.00 power-amp, negative feedback, power-supply, output-transformer, and speaker-impedance parameters (partitioned from `AMP` alongside the `preamp` and `eq_output` splits)

---

## 1. Overview

The **Power Amp, Negative Feedback, Power Supply, Output Transformer, and Speaker Impedance** half of the FM9 **Amp** block (`AMP`, split `poweramp`) is the physical heart of Fractal Audio's Cygnus X-4 modeling engine. Rather than appending a generic waveshaper and static cab EQ after a preamp, the FM9 solves the coupled, non-linear electrical and electromechanical equations of a complete tube output stage: master-volume placement (`Pre-Triode`, `Pre-PI`, or `Post-PI`), phase-inverter overdrive and bias excursion, push-pull or cathode-biased power tubes (`26` modeled tube/solid-state types), dynamic B+ and screen-grid power-supply sag (`AC` full-wave ripple or stiff `DC`, plus `Variac` mains scaling), output-transformer bandwidth, turns-ratio matching, and core saturation, a frequency-dependent **Negative Feedback (NFB)** loop (`69` modeled feedback topologies plus FW 13.00-era **NFB Compensation**), and a **112-curve** reactive speaker impedance load with cone breakup, sub-low thump, voice-coil thermal compression, and Dyna-Cab auto-matching (`Auto Spkr Z`).

### Internal Signal Path & Coupled Feedback Loops

```text
                       ┌──────────────────── Power Supply Rail ─────────────────────┐
                       │  Variac (50–150%) ──► Supply Type (AC/DC) & Line Freq      │
                       │  ──► Supply Sag + B+ Time Constant ──► Screen Freq / Q     │
                       │  └──► Preamp Sag (ON/OFF -> feeds Preamp B+ rails)         │
                       └───────────────────────┬──────────────────────────┬─────────┘
                                               ▼ (sagging B+)             ▼ (screen V)
Preamp Out ──► [MV: PRE-TRIODE / PRE-PI] ──► Phase Inverter ──► [MV: POST-PI]
               (Master, MV Trim, MV Cap,     (PI Ratio,         (Global Master on
                Global Master)                PI Excursion)      dual-MV models)
                                                   ▲                      │
                                                   │ (inverted NFB)       ▼
                       ┌───────────────────────────┴──────────┐   Power Tubes (26 Types)
                       │  NFB Loop (Beta, Fbtype [69],        │   Bias, Bias Type, Bias X,
                       │  Presence, Presfreq, Presshift,      │   Bias/Excursion/Recovery,
                       │  Depth, Depthfreq)                   │   PA/Grid Hardness, PA Offset,
                       │  [or Hi Cut when NFB = 0 / Class-A]  │   Dynamic Damping (Dynimp),
                       └───────────────────────────▲──────────┘   Feedforward Poles 1 & 2
                                                   │                      │
                                                   │                      ▼
                                                   │              Output Transformer
                                                   │              (XF HPF, XF LPF, XF Match,
                                                   │               XF Drive)
                                                   │                      │
                                                   └──────┬───────────────┘
                                                          ▼
                                            Reactive Speaker Load (112 Curves)
                                            Auto Spkr Z, Speaker Impedance Curve,
                                            Cab Resonance, Speaker DCR, LF/HF Freq/Gain/Q,
                                            Speaker Compliance, Speaker Compression (Motor Drive
                                            + MD Time), Speaker Thump, Speaker Drive + Breakup
                                                          │
                                                          ▼
                                            NFB Compensation (ON/OFF: volume parity)
                                            ──► Output EQ / Dynamics / Level (eq_output split)
```

### Five Core Engineering Rules for FM9 Power-Amp Modeling

1. **Master Volume Is a Tone & Feel Control — NEVER a Loudness Control:** `DISTORT_MASTER` determines how hard the phase inverter, power tubes, output transformer, power supply, and virtual speaker are driven. Always match preset and scene loudness with Amp `Level` (`DISTORT_LEVEL`, in the `eq_output` split), never with `Master`.
   - **Non-Master-Volume & Vintage Class-A Amps** (Plexi 1959/1987x, Tweed 5E3/Bassguy, Blackface Deluxe/Twin, Class-A 30W/AC-20, Hipower): Historically had no master volume, so Fractal defaults `Master` near `10.0` (or `7.0–10.0` sweet spot) to capture authentic power-tube compression and bloom.
   - **Modern High-Gain Master-Volume Amps** (5153, Recto, USA IIC+/Mark V, Soldano, Friedman, Brit 800, Dizzy, Fas Modern): Generate their gain structure in the preamp and rely on a clean, high-headroom power section; their working `Master` sweet spot is **`2.5–4.5`** (pushing past `5.5–6.0` makes low-end palm mutes flubby and congested).
2. **Negative Feedback (`DISTORT_BETA` / `DISTORT_FBTYPE`) Gates Three Major Behaviors:**
   - **Tightness & Damping:** High NFB linearizes the power amp, lowers output impedance, tightens bass, and delays clipping until a sharper knee. Low or zero NFB loosens bass, softens compression, and maximizes raw touch sensitivity.
   - **`Presence` & `Depth` vs. `Hi Cut`:** Both `Presence` and `Depth` operate *inside* the NFB loop. On no-NFB Class-A amps (`Class-A 30W`, `AC-20`, `Matchbox`, `Fbtype = AC-30 / NULL`, or whenever `Beta = 0`), `Presence` and `Depth` cannot operate as NFB controls — `Depth` becomes inactive and **`Hi Cut` (`DISTORT_PAHICUT`)** takes over as the authentic post-power-amp treble snubber filter.
   - **Speaker Impedance Interaction Strength:** High NFB flattens the frequency response swings induced by the reactive speaker load (`DISTORT_SPKRMODEL`); zero NFB lets the full LF resonant peak and HF inductive rise sculpt the power-amp response unimpeded.
3. **FW 13.00 `NFB Compensation` (`DISTORT_NFBCOMP`):** Changing `Beta` (Negative Feedback) inherently changes closed-loop gain ($A_{CL} = A / (1 + \beta A)$) and thus output loudness. `NFB Compensation = ON` (default) automatically compensates output volume — affecting **volume only, with zero tonal change** — so you can judge NFB damping without louder-sounds-better bias.
4. **Speaker Impedance Curve (`DISTORT_SPKRMODEL`) & `Auto Spkr Z` (`DISTORT_AUTO_SPKR_Z`):** Because tube power amps have relatively high output impedance (low damping factor), the speaker's non-flat impedance curve (a large low-frequency resonance peak $F_s$ around `60–130 Hz` plus a rising high-frequency voice-coil inductive slope) directly alters power-amp frequency response and dynamic feel. Enabling `Auto Spkr Z = ON` automatically locks the Amp block's curve to the active Dyna-Cab in the corresponding `Cab` block.
5. **FRFR / Direct vs. Real Guitar Cabinet Routing:**
   - **FRFR / Studio Monitors / IEMs / Recording:** Keep `Paonoff = ON`, match `Speaker Impedance Curve` (manually or via `Auto Spkr Z = ON`), and use `Speaker Thump`, `Speaker Compression` (`Motordrive`), and `Speaker Drive` to restore "amp-in-the-room" physicality.
   - **FM9 -> External Tube Power Amp + Real Guitar Cab:** Set `Paonoff = OFF` (decoupled from `Supply Sag` — no longer requires zeroing Supply Sag!), bypass the `Cab` block, and set `Speaker Compression` / `Speaker Drive` / `Speaker Thump` / `Cab Resonance` to `0` so the real hardware power section and cab aren't doubled.
   - **FM9 -> Flat Solid-State Power Amp (e.g., Matrix / SD PowerStage) + Real Guitar Cab:** Keep `Paonoff = ON`, bypass the `Cab` block, disable `Auto Spkr Z`, match `Speaker Impedance Curve` to the real cab (or dial `Cabresonance` down / use `Resistive Load` if bass doubles up), and set `Motordrive` (Speaker Compression), `Speaker Drive`, `Spkrdynamics` (Speaker Compliance), and `Speaker Thump` to `0` because the physical speaker already produces cone excursion and thermal voice-coil compression.

---

## 2. Modeled Vocabularies & Circuit Families (Large Enums)

Three controls in this split carry large hardware-mined vocabularies (`69`, `26`, and `112` entries) documented at the parameter level (without per-value XML `<types>` expansion):

### A. Power Tube Types — `DISTORT_TUBETYPE` (`26` Options)

Selecting a tube type updates plate curves, knee voltage (`Pahardness`), grid clipping character (`Gridhardness`), dynamic plate impedance (`Dynimp` / Dynamic Damping), and harmonic ratios:

| Family | FW 13.00 Options (`DISTORT_TUBETYPE`) | Sonic & Circuit Character |
|---|---|---|
| **American Beam Tetrodes (6L6 / 5881)** | `5881`, `6L6GB`, `6L6GC GE`, `6L6GC JJ`, `6L6GC SVET` | High clean headroom, deep tight bass, scooped/glassy upper mids, smooth compression. `5881`/`6L6GB` break up earlier and warmer (Tweed/Soldano); `6L6GC` variants deliver classic Fender Twin/Mesa Boogie punch (`GE` crisp vintage, `JJ` darker/thicker mids, `SVET` balanced chime). |
| **British Pentodes & 6CA7/KT77** | `EL34 MULL`, `EL34 JJ`, `EL34 SVET`, `6CA7 JJ`, `6CA7 AMP`, `KT77 JJ` | Rich, aggressive upper-midrange crunch, complex harmonic grind, earlier power-tube breakup than 6L6. `EL34 MULL` (Mullard) is the benchmark woody Plexi crunch; `EL34 JJ` is darker/thicker; `EL34 SVET` is bright/cutting; `6CA7` (American beam-tetrode EL34 equivalent, `AMP` = Amperex, EVH-era) adds tighter low end and broader frequency extremes; `KT77 JJ` bridges EL34 mid growl with 6L6 low-end authority. |
| **Small-Glass EL84 & 6V6 / Compact Pentodes** | `EL84/6BQ5`, `EL84 JJ`, `EL84 MULL`, `6V6GT GE`, `6V6GT TUNG`, `6973`, `6AQ5` | `EL84` variants deliver chimey, jangly Class-A Vox/Matchless shimmer with compressed, singing overdrive (`MULL` sweet/creamy, `JJ` punchier). `6V6GT` (`GE` crisp Fender Deluxe, `TUNG` Tung-Sol warm/woody) offers sweet, compressed low-wattage American crunch. `6973` (Supro/Valco) gives raw, gnarly vintage mids; `6AQ5` is a miniature 7-pin 6V6-class tube with compact, focused breakup. |
| **High-Power Tetrodes (KT66 / KT88 / 6550)** | `KT66 GEN`, `KT66 JJ`, `KT88 GEN`, `KT88 JJ`, `6550 SVET`, `6550 TUNG` | Massive clean headroom, stiff low-end tracking, wide bandwidth. `KT66` (`GEN` = Genalex Gold Lion) nails JTM45 blues-breaker bloom and girth; `KT88` and `6550` (`SVET` Svetlana, `TUNG` Tung-Sol) drive brutal Fryette/VHT, Zakk Wylde JCM800, Ampeg SVT, and modern downtuned metal rigs with thunderous sub-low authority and slow onset of saturation. |
| **Directly-Heated Triode** | `300B` | Iconic hi-fi single-ended triode — ultra-low plate impedance, lush even-order warmth, super-soft overload knee, and distinctive touch-sensitive bloom for boutique clean/edge-of-breakup experiments. |
| **Solid-State Output Stage** | `TRANSISTOR` | Models a linear solid-state output stage (such as Roland JC-120 / Jazz 120 or ultra-stiff bass/clean power amps) with virtually flat damping, minimal tube compression, and crisp, abrupt overload when clipped. |

### B. Negative Feedback / Presence & Depth Network Topologies — `DISTORT_FBTYPE` (`69` Options)

The `69` modeled feedback networks (`BASSGUY`, `PLEXI`, `BRIT 800`, `BRIT 1987x`, `SOLO 100`, `RUMBLE`, `XTC`, `JR BLUES`, `RECTO ORG`, `FRYETTE`, `6160`, `IDEAL`, `AC-30`, `SHIVER OLD`, `CAMERON`, `BRIT JVM`, `TRIPTIK`, `CALI`, `GERMAN V4`, `TRIP-TIK`, `WRECKER`, `RECTO RED`, `DEUTSCH WILDE`, `FRIEDMAN`, `TUCANA`, `5153 100W`, `TERRIER`, `MARK IIC`, `MARK IV RHY`, `MATCHBOX`, `SUPER 6G4`, `CONCERT 6G12`, `NULL`, `PLEXI 50W`, `SHIVER NEW`, `UBER`, `DIZZY`, `ATOMICA`, `FASTROD`, `TX STAR`, `CORNFORD`, `CAPT HOOK`, `AFS100`, `SPAWN NITROUS`, `USA JP IIC+`, `SUPREMO TREM`, `BRIT JM45`, `MATCHBOX D-30`, `ARCHEAN`, `DELUXE VERB`, `DOUBLE VERB`, `VIBRATO LUX`, `TREMOLO LUX`, `FAS CLASSIC`, `KOMET`, `HIPOWER`, `USA SUB BLUES`, `FAS BROOTALZ`, `ENERGYBALL`, `CITRUS RV50`, `BASSGUY RI`, `REVV GENERATOR`, `5153 50W`, `5153 STEALTH`, `JS410`, `MARK V`, `BRIT SILVER`, `PLEXI 2204`, `BRIT 6100`) replicate the exact NFB loop filter, Presence pot/cap tap, and Depth/Resonance passive components of each lineage:
- **`NULL` & No-NFB Class-A Topologies (`AC-30`, `MATCHBOX`, `MATCHBOX D-30`, `RECTO RED` modern-style):** Minimal or zero negative feedback; `Hi Cut` controls top-end roll-off and speaker impedance peaks exert full influence.
- **`IDEAL`:** Idealized, textbook symmetrical NFB shelving network without vintage circuit quirks or pot-taper dead zones.
- **Classic British / Fender / Modern High-Gain Networks:** E.g., `PLEXI` / `BRIT 800` / `BRIT 1987x` (classic Marshall 0.1 µF/0.68 µF Presence taper and resonant feedback tap), `5153 100W` / `5153 50W` / `5153 STEALTH` / `6160` (tight Resonance/Presence high-gain damping), `MARK IIC` / `USA JP IIC+` / `MARK V` (Mesa pull-shift Presence curves), `RECTO ORG` vs. `RECTO RED` (Vintage damped vs. Modern raw/unfiltered feel), `FRYETTE` / `DIZZY` / `REVV GENERATOR` (ultra-tight modern damping).

### C. Speaker Impedance Curves — `DISTORT_SPKRMODEL` (`112` Options)

FW 13.00 includes `112` measured electrical impedance profiles spanning:
- **Neutral Reference:** `Resistive Load` (flat pure resistance — no LF resonance peak or HF inductive rise; ideal for pure preamp tests or avoiding double-resonance with physical cabs).
- **Reactive Load Boxes (`5`):** `Load Box LB-2 UK`, `Load Box LB-2 US` (Fractal X-Load LB-2), `Oxbow Loadbox` (UA OX), `Double Notes Loadbox` (Two Notes Torpedo), `Suhr Reactive Load`.
- **Small Combos & 1x8 / 1x10 / 1x12 (`35+`):** `1x8 5F1 Tweed`, `1x8 Princetone`, `1x10 Princetone NR/BF/SF`, `1x10 Metro Blues`, `1x12 Deluxe Verb / RI / Tweed / Oxford`, `1x12 Tweed Emmi / Alnico Blue / C12Q`, `1x12 Class-A 15W / Blue`, `1x12 AC-20 DLX`, `1x12 V30`, `1x12 Brit G12H55 / G12H75 / G12T / G12T-75`, `1x12 Dirty Shirley EV12L`, `1x12 USA Ext EV12L`, `1x12 Friedman`, `1x12 Scholz`, `1x12 Black Magick`, `1x12 Blankenship V30`, `1x12 Brit JM T652 Pre-Rola`, `1x12 Citrus CV30`, `1x12 Suhr ACE50`, `1x12 JM G12H Pre-Rola`, `1x12 Mr Z G12H`, etc. (typically higher, broader open-back LF resonance peaks around `95–130 Hz` and lively midrange bloom).
- **2x10 / 2x12 / 1x15 Cabs (`22+`):** `2x10 Super`, `2x10 Vibrato Lux`, `2x10 Heart Key`, `2x12 Double Verb / SF`, `2x12 Class-A 30W / Silver / Greenback / Pre-Rola`, `2x12 Match Chief / Matchbox DC-30`, `2x12 TX Star`, `2x12 Recto`, `2x12 5153 Stealth`, `2x12 Jazz 120 1 / 2`, `2x12 Two Stone 1265`, `2x12 Dizzy RV`, `2x12 Citrus JR CV30`, `2x12 DSL K100`, `1x15 Vibrato Verb`, `1x15 Portabass`, `1x15 Heart Key`.
- **4x10 & Closed-Back 4x12 Stacks (`40+`):** `4x10 Bassguy / RI`, `4x10 Brit JM45`, `4x10 Super Verb`, `4x10 1965B G10L`, `4x10 SV Bass`, `8x10 SV Bass`, `4x12 Brit TV / Greenback / Basketweave / Basketweave T1511 / Brit 800 / Brit AX / 1960BV / Brit 1960B T1221 / Brit 1960B T75 / 1960B Creamback`, `4x12 Recto Large / Small / Slant / Straight`, `4x12 5153 / 5153 Stealth`, `4x12 PVH 6160`, `4x12 Friedman`, `4x12 Citrus / Citrus 70s`, `4x12 Hipower / Pete T / Lindsey B`, `4x12 Solo 100`, `4x12 Rumble`, `4x12 Euro`, `4x12 Uber V30+T75`, `4x12 Lerxst Omega`, `4x12 London Town Tall`, `4x12 USA MC90 / Semi-Open` (characterized by strong, tight closed-back dual/single LF resonance peaks around `75–115 Hz` delivering signature stack punch and chest thump).

---

## 3. Parameters (All 58 Authoritative FW 13.00 Controls)

### Group A — Master Volume Architecture & Power Amp Enable (6 Controls)

#### `DISTORT_MASTER` (Label: "Master", pid=15) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Models the primary amplifier Master Volume potentiometer (`0` to `10`), controlling signal amplitude entering the virtual power amplifier (at the circuit point set by `DISTORT_MVPOSITION`). Drives power-tube plate/grid clipping, phase-inverter saturation, power-supply current draw (`Supply Sag`), transformer core saturation, and speaker dynamics. When `DISTORT_PAONOFF = OFF`, reverts to a clean linear post-preamp volume control.
- **FUNCTIONAL:** Shapes power-amp distortion, compression, low-end bloom, and dynamic feel — **never use `Master` for preset volume matching** (use `Level`). On non-MV vintage/Class-A amps (`Plexi`, `Deluxe Verb`, `Class-A 30W`), run `7.0–10.0` (defaults near `10.0` for full authenticity). On modern high-gain MV amps (`5153`, `Recto`, `USA IIC+`, `Brit 800`, `Friedman`), keep in the **`2.5–4.5`** sweet spot for tight, articulate palm mutes; above `5.5` low-end tracking softens and compresses heavily.
- **INTERDEPENDENCIES:** Directly drives `DISTORT_SUPPLYSAG`, `DISTORT_BIASEXCURSION`, `DISTORT_PIEXCURSION`, `DISTORT_XDRIVE`, `DISTORT_SPKRDRIVE`, `DISTORT_SPKRTHUMP`, and `DISTORT_MOTORDRIVE` (none engage heavily until `Master` pushes current through the power stage). Scaled by `DISTORT_MVTRIM`; bypass-trebled at low settings by `DISTORT_MVCAP`; circuit placement set by `DISTORT_MVPOSITION`; paired with `DISTORT_GLOBALMASTER` on dual-master amps (`JS410`, `TX Star`); always rebalance overall output loudness via `DISTORT_LEVEL`.

#### `DISTORT_MVTRIM` (Label: "Mvtrim", pid=83) — cont `[0.1 .. 10]`, log taper
- **TECHNICAL:** Pre-power-amp gain multiplier (`0.1` to `10`, log taper; nominal `1.0`) that scales the signal level applied to the Master Volume / power-amp drive stage without altering the Master knob's taper position.
- **FUNCTIONAL:** Acts as a fine-range extender for `Master`. Values above `1.0` (`1.2–2.5`) slam the phase inverter and power tubes harder for earlier power-amp saturation on lower-gain or non-MV models (or when `Master = 10` still isn't breaking up enough); values below `1.0` (`0.4–0.8`) increase clean headroom and give finer low-volume resolution on aggressively loud amps whose Master knob jumps from quiet to saturated between `1.0` and `2.5`.
- **INTERDEPENDENCIES:** Multiplies the effective drive of `DISTORT_MASTER` and `DISTORT_GLOBALMASTER`; increasing `Mvtrim` increases current draw into `DISTORT_SUPPLYSAG` and shifts the onset of `DISTORT_PIEXCURSION` and `DISTORT_BIASEXCURSION`. Re-level presets with `DISTORT_LEVEL` after changing.

#### `DISTORT_MVCAP` (Label: "Mvcap", pid=37) — cont `[1 .. 1000 pF]`, log taper
- **TECHNICAL:** Sets the capacitance (`1` to `1000 pF`, log taper) of the virtual bright (treble-bleeder) capacitor wired across the wiper and top lug of the Master Volume potentiometer. A setting of `1 pF` effectively defeats the capacitor.
- **FUNCTIONAL:** Prevents high-frequency dulling when `Master` is turned down by allowing treble to bypass the pot's series resistance. At `1 pF`, lowering `Master` keeps tone darker and smoother; values from `47–500 pF` preserve pick snap and glassy presence at low `Master` settings (`1.5–4.0`), while `500–1000 pF` can sound piercing or fizzy at low `Master` on bright amps. Effect vanishes as `Master` approaches `10.0` (pot resistance drops to zero).
- **INTERDEPENDENCIES:** Audible impact is **inversely proportional** to `DISTORT_MASTER` — maximum treble bypass occurs at low-to-mid `Master` (`1.5–5.0`), diminishing to zero at `Master = 10.0`. Interacts strongly with `DISTORT_PRESENCE` and preamp `Bright Cap` (`DISTORT_BRIGHTCAP`).

#### `DISTORT_MVPOSITION` (Label: "Mvposition", pid=55) — enum (`3` options)
- **TECHNICAL:** Selects the physical insertion node of the Master Volume potentiometer within the amplifier schematic (`PRE-PI`, `POST-PI`, or `PRE-TRIODE`).
- **FUNCTIONAL:** Enables classic amp-tech master-volume mods (such as a Lar/Mar PPIMV) on any model, shifting whether the phase inverter or an intermediate triode clips before attenuation.
- **INTERDEPENDENCIES:** Directly changes how `DISTORT_MASTER` interacts with the phase inverter (`DISTORT_PI_RATIO`, `DISTORT_PIEXCURSION`) and NFB loop (`DISTORT_BETA`, `DISTORT_PRESENCE`, `DISTORT_DEPTH`). In `POST-PI`, turning `Master` down reduces NFB loop gain, making `Presence` and `Depth` progressively less effective.
- **ENUM VALUES:**
  - `PRE-PI` (ordinal 0):
    - *Technical:* Places the Master Volume immediately *before* the phase inverter input (the standard Marshall JCM800 / modern high-gain MV architecture).
    - *Functional:* Default for most MV amps. Turning `Master` down keeps both the phase inverter and power tubes clean and tight while preserving full `Presence`/`Depth` NFB range.
  - `POST-PI` (ordinal 1):
    - *Technical:* Places a dual-gang Master Volume *after* the phase inverter and immediately ahead of the power-tube grids (classic Post-Phase-Inverter Master Volume / Lar/Mar PPIMV modification).
    - *Functional:* Lets the phase inverter clip and compress even at low `Master` settings, delivering raw, aggressive, chewy crunch on vintage Plexis and non-MV circuits without cranking power tubes — note that `Presence` and `Depth` weaken as `Master` is turned down because the MV sits inside the NFB loop.
  - `PRE-TRIODE` (ordinal 2):
    - *Technical:* Places the Master Volume ahead of the final preamp driver triode preceding the phase inverter (authentic to Hiwatt / `Hipower` and certain British topologies).
    - *Functional:* Produces a cleaner, stiffer, ultra-high-headroom master volume taper that keeps both the final driver triode and phase inverter out of saturation at moderate settings, ideal for bold, pedal-platform clarity.

#### `DISTORT_GLOBALMASTER` (Label: "Globalmaster", pid=144) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Secondary master-volume attenuation stage (`0` to `10`, linear taper) added in modern firmware (Axe-Fx III FW 24.00 / FM9 equivalent) to model real amplifiers with both a per-channel Master Volume and an overall Global/Output Master (e.g., Marshall `JS410` and Mesa Lonestar `TX Star`).
- **FUNCTIONAL:** Works in series with `DISTORT_MASTER` (which acts as the Channel Master on dual-master models). On `TX Star` and `JS410`, lowering `Globalmaster` while keeping `Master` higher alters power-stage drive and authentically reproduces the physical Global Master's interaction with the `Presence` circuit; leaving it at its model default preserves standard single-MV behavior on models without a dual-master circuit.
- **INTERDEPENDENCIES:** Cascades directly with `DISTORT_MASTER` and `DISTORT_MVTRIM` to set total drive into the power tubes, and on models like `TX Star` authentically interacts with `DISTORT_PRESENCE` and the NFB loop. Never substitute for `DISTORT_LEVEL` when leveling presets.

#### `DISTORT_PAONOFF` (Label: "Paonoff", pid=140) — enum (`2` options)
- **TECHNICAL:** Per-block Power Amp Modeling enable/disable switch (`OFF` / `ON`, decoupled from `DISTORT_SUPPLYSAG` in modern Fractal firmware so setting Supply Sag to `0` no longer kills the power section).
- **FUNCTIONAL:** Leave `ON` for all FRFR, direct-to-FOH, studio, headphone, and flat solid-state-power-amp rigs. Switch to `OFF` exclusively when routing the FM9 Amp block's preamp output into a physical external tube guitar power amp (or a tube amp's FX return) driving a real cabinet, preventing stacked power-amp compression and EQ coloration.
- **INTERDEPENDENCIES:** When `OFF`, bypasses virtual power tubes, phase inverter, output transformer, power supply sag, NFB (`Presence`/`Depth`/`Hi Cut`), and speaker impedance modeling; `DISTORT_MASTER` becomes a clean post-preamp level trim. Overrides block-level power-amp processing even if Global Power Amp Modeling is `ON` in FM9 Setup.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Bypasses the virtual power amplifier, phase inverter, NFB network, power supply, output transformer, and reactive speaker load for this Amp block; `Master` operates as a linear gain control.
    - *Functional:* Select when running the FM9 into a real external tube power amp + physical guitar cabinet (e.g., 4-Cable Method into an amp's FX return or a Fryette/Mesa tube power amp) with the Cab block bypassed.
  - `ON` (ordinal 1):
    - *Technical:* Engages the full Cygnus X-4 component-modeled power amplifier, NFB loop, power supply, output transformer, and speaker impedance simulation.
    - *Functional:* Standard operating mode for direct/FRFR, recording, headphones, and neutral solid-state power-amp setups.

---

### Group B — Negative Feedback, Presence, Depth & Hi Cut (8 Controls)

#### `DISTORT_BETA` (Label: "Beta", pid=31) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Sets the **Negative Feedback (NFB)** loop factor ($\beta$, `0` to `10`, linear taper — historically labeled *Negative Feedback* or *Damping*), controlling the proportion of the output-transformer secondary signal fed back out of phase into the phase inverter tail. Closed-loop gain follows $A_{CL} = A / (1 + \beta A)$, reducing distortion, flattening frequency response, and lowering effective output impedance (raising damping factor).
- **FUNCTIONAL:** One of the fastest "feel" sculptors in the entire Amp block. At **`0.0`**, NFB is completely disconnected — tone becomes looser, rawer, warmer, louder-feeling, and maximally sensitive to the `Speaker Impedance Curve` (classic Vox AC30 / Recto Modern / vintage non-NFB feel). Moderate values (**`2.5–5.0`**) deliver classic Plexi/Fender balanced punch. High values (**`6.0–10.0`**) produce ultra-tight, stiff, articulate bass and clean headroom until a sharp, sudden clipping knee (modern metal, Fryette/Hiwatt authority).
- **INTERDEPENDENCIES:** Directly gates **`DISTORT_PRESENCE`** and **`DISTORT_DEPTH`** (both weaken as `Beta` drops and cease functioning as NFB controls at `0.0`, where **`DISTORT_PAHICUT`** takes over treble control). Strongly scales how prominently **`DISTORT_SPKRMODEL`** (`Speaker Impedance Curve`) shapes tone (lower `Beta` = stronger LF resonance peak and HF inductive rise). Output volume shifts caused by changing `Beta` are automatically canceled when **`DISTORT_NFBCOMP = ON`**. Circuit filter voicing is determined by **`DISTORT_FBTYPE`**.

#### `DISTORT_FBTYPE` (Label: "Fbtype", pid=43) — enum (`69` options, parameter-level doc)
- **TECHNICAL:** Selects the modeled **Negative Feedback / Presence & Depth network topology** (`69` circuit blueprints including `IDEAL`, `NULL`, `AC-30`, and 66 amp-specific NFB circuits from `BASSGUY` through `BRIT 6100`). Defines the passive RC filter network, pot taper, and feedback tap structure connecting the output transformer secondary back into the phase inverter.
- **FUNCTIONAL:** Auto-populated by `Amp Type` (`DISTORT_TYPE`) to match the modeled hardware's exact Presence/Depth voicing and feedback behavior. Swapping `Fbtype` performs instant power-amp NFB mods — e.g., switching a Marshall to `5153 100W` or `FRYETTE` for tighter modern resonance, `IDEAL` for smooth symmetrical Presence/Depth sweep, or `AC-30` / `NULL` for un-damped Class-A bloom where `Hi Cut` controls top end.
- **INTERDEPENDENCIES:** Governs the response curve of `DISTORT_PRESENCE`, `DISTORT_PRESFREQ`, `DISTORT_PRESSHIFT`, `DISTORT_DEPTH`, and `DISTORT_DEPTHFREQ`, and works hand-in-hand with `DISTORT_BETA` (amount of feedback) and `DISTORT_PAHICUT` (active on non-NFB networks such as `AC-30` and `NULL`). Resets whenever `DISTORT_TYPE` changes.

#### `DISTORT_NFBCOMP` (Label: "NFB Compensation", pid=146) — enum (`2` options)
- **TECHNICAL:** Automatic output-level compensation toggle (`OFF` / `ON`, default `ON`) for the negative-feedback loop (introduced in Axe-Fx III FW 23.03 / FM9 FW 6.x+ and standard in FW 13.00). Counteracts the inverse closed-loop gain shift ($1 / (1 + \beta A)$) at the Amp block's output whenever `DISTORT_BETA` (Negative Feedback) is modified. Affects **output volume strictly — zero tonal or frequency-response coloration**.
- **FUNCTIONAL:** Keep `ON` during normal preset building and live tweaking so lowering `Beta` doesn't cause a massive volume jump (or raising `Beta` a volume drop) that tricks your ears into misjudging tone and tightness. Toggle `OFF` only when deliberately replicating the raw, uncompensated loudness jump of a real chassis NFB bypass/toggle switch (such as switching a Rectifier from Vintage to Modern or disabling NFB on a hot-rodded Plexi).
- **INTERDEPENDENCIES:** Directly coupled to `DISTORT_BETA` (Negative Feedback) and NFB-loop parameters (`DISTORT_PRESENCE`, `DISTORT_DEPTH`). Requires `DISTORT_PAONOFF = ON`; when set to `OFF`, compensate overall loudness changes manually with `DISTORT_LEVEL`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Disables automatic output-volume gain normalization across the NFB loop, letting changes in `DISTORT_BETA` alter Amp block output amplitude exactly as closed-loop gain shifts on a physical tube amplifier.
    - *Functional:* Choose when chasing uncompensated chassis-accurate NFB switch volume jumps or deliberately driving downstream blocks harder as NFB is reduced.
  - `ON` (ordinal 1):
    - *Technical:* Automatically calculates and applies exact makeup/attenuation gain at the Amp block output to keep perceived loudness constant across `DISTORT_BETA` adjustments without altering harmonic content or EQ.
    - *Functional:* Default and recommended setting for nearly all workflows — lets you audition tight vs. loose NFB damping at matched loudness without breaking scene/preset leveling.

#### `DISTORT_PRESENCE` (Label: "Presence", pid=30) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Shapes upper-mid and high-frequency power-amp response (`0` to `10`, linear taper) by shunting high frequencies out of the negative-feedback loop (reducing high-frequency NFB increases HF closed-loop gain *and* softens HF transfer-function distortion simultaneously). On amp models that lack NFB (`DISTORT_BETA = 0` or no-NFB Class-A circuits), Presence cannot function as an NFB control and `DISTORT_PAHICUT` (`Hi Cut`) takes over treble attenuation.
- **FUNCTIONAL:** Primary control for helping a guitar cut through cymbals and dense mixes without adding brittle preamp fizz. Low values (`1.5–3.5`) darken and smooth bright/shrill guitars; mid-to-high values (`4.5–7.5`) add crisp pick definition, chime, and upper-harmonic air; extremes (`8.5–10.0`) add aggressive sizzle and edge. Because it works inside the NFB loop, Presence adds more organic "openness" than a static post-EQ treble boost.
- **INTERDEPENDENCIES:** **Gated by `DISTORT_BETA` (Negative Feedback) and `DISTORT_PAONOFF = ON`** — inactive as an NFB control if `Beta = 0` or Power Amp Modeling is `OFF` (on no-NFB amps like `Class-A 30W` / `AC-20`, use `DISTORT_PAHICUT` instead). Corner frequency is scaled by `DISTORT_PRESFREQ`, voicing shifted by `DISTORT_PRESSHIFT`, topology defined by `DISTORT_FBTYPE`, and range reduced if `DISTORT_MVPOSITION = POST-PI` at low `Master`.

#### `DISTORT_PRESFREQ` (Label: "Presfreq", pid=32) — cont `[0.1 .. 10]`, log taper
- **TECHNICAL:** Dimensionless frequency multiplier (`0.1` to `10`, log taper; nominal model baseline near `1.0`) that scales the virtual capacitance/corner frequency of the power-amp Presence network inside the NFB loop.
- **FUNCTIONAL:** Lets you relocate *where* the `Presence` knob bites. Lowering `Presfreq` below default moves the Presence boost downward into the upper midrange (`1.5–3 kHz`) for vocal rock snarl and Marshall bark; raising it above default shifts Presence higher (`4–8+ kHz`) for airy glass, sparkle, and sizzle without upper-mid honk.
- **INTERDEPENDENCIES:** Only audible when `DISTORT_PRESENCE` is actively shaping an active NFB loop (`DISTORT_BETA > 0` and `DISTORT_PAONOFF = ON`). Scaling interacts directly with the baseline circuit defined by `DISTORT_FBTYPE` and `DISTORT_PRESSHIFT`.

#### `DISTORT_PRESSHIFT` (Label: "Presshift", pid=110) — enum (`2` options)
- **TECHNICAL:** Models the physical **Pull-Shift / Presence Shift** switch found on amplifiers such as Mesa/Boogie Mark-series heads (switching an alternate RC capacitor/voicing value into the Presence feedback circuit).
- **FUNCTIONAL:** Instant two-position re-voicing of the Presence band — shifts the Presence corner frequency and contour to alter upper-mid aggression versus airy treble sheen (classic Mark IIC+ / Mark IV / Mark V pull-presence lead voicing).
- **INTERDEPENDENCIES:** Requires active NFB (`DISTORT_BETA > 0`) and `DISTORT_PAONOFF = ON`; operates directly on `DISTORT_PRESENCE` alongside `DISTORT_PRESFREQ` and `DISTORT_FBTYPE`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Standard unshifted Presence feedback capacitor and voicing network for the selected `Fbtype`.
    - *Functional:* Default position for tighter, higher-centered presence sparkle and balanced rhythm cut.
  - `ON` (ordinal 1):
    - *Technical:* Engages the alternate Presence Shift RC network (modeled after Mesa Mark-style pull-presence circuitry), shifting the Presence corner frequency and shelf voicing.
    - *Functional:* Engage for thicker, more aggressive upper-midrange lead bite and singing sustain that stands forward in a dense band mix.

#### `DISTORT_DEPTH` (Label: "Depth", pid=26) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Power-amp low-frequency resonance boost (`0` to `10`, linear taper — also called *Resonance* or *Girth* on Peavey 5150/5153, Soldano, and Mesa amps). Operates inside the negative-feedback loop by rolling off low-frequency feedback below `DISTORT_DEPTHFREQ`, increasing low-end gain and allowing the speaker's LF impedance peak to bloom.
- **FUNCTIONAL:** Adds massive, chest-thumping low-end girth and 4x12 weight post-distortion — far tighter and more musical than boosting preamp `Bass` (which muddies overdrive stages). Use `0.0–2.0` for surgical djent/modern metal clarity; `2.5–5.0` for thick rock/metal rhythm punch; `6.0–8.5` for huge stadium sub-lows at lower monitoring volumes (watch out for boominess on live PA subwoofers).
- **INTERDEPENDENCIES:** **Strictly gated by `DISTORT_BETA > 0` and `DISTORT_PAONOFF = ON`** — completely inactive on zero-NFB Class-A models (`Class-A 30W`, `AC-20`, `Fbtype = NULL/AC-30`). Center/corner frequency set by `DISTORT_DEPTHFREQ`; multiplies strongly with the LF peak of `DISTORT_SPKRMODEL` (`Spkrlfreq`/`Spkrlfgain`) and `DISTORT_SPKRTHUMP`; weakens at low `Master` when `DISTORT_MVPOSITION = POST-PI`.

#### `DISTORT_DEPTHFREQ` (Label: "Depthfreq", pid=35) — cont `[50 .. 500 Hz]`, log taper
- **TECHNICAL:** Sets the corner/center frequency (`50` to `500 Hz`, log taper) of the low-frequency negative-feedback bypass network controlled by `DISTORT_DEPTH`.
- **FUNCTIONAL:** Tunes the pitch of your power-amp low-end weight. Setting `60–110 Hz` targets pure sub-low chest kick aligned with a 4x12 cabinet's resonant frequency (keeps guitar out of lower-mid mud); `120–200 Hz` adds punchy warmth and palm-mute body; `220–400 Hz` thickens thin single-coil rigs into low-mid meat (avoid high values with high `Depth` on 7/8-string guitars or bass tracks).
- **INTERDEPENDENCIES:** Has zero effect when `DISTORT_DEPTH = 0`, `DISTORT_BETA = 0`, or `DISTORT_PAONOFF = OFF`. Tune in tandem with `DISTORT_SPKRLFREQ` (aligning `Depthfreq` near `Spkrlfreq` maximizes cabinet-coupled thump; staggering them spreads low-end warmth more evenly).

#### `DISTORT_PAHICUT` (Label: "Hi Cut", pid=139) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Models a passive post-phase-inverter / power-amp high-frequency snubber / low-pass shelving filter (`0` to `10`, linear taper — classically the Vox AC30 "Tone Cut" capacitor-potentiometer wired across the push-pull phase inverter outputs). Turning clockwise *increases* high-frequency attenuation.
- **FUNCTIONAL:** The essential treble-taming control on non-NFB Class-A amps (`Class-A 30W`, `Class-A 15W`, `AC-20`, `Matchbox`) where traditional NFB `Presence` does not exist — `0.0` is completely wide open and chimey, `2.5–5.0` rounds off ice-pick Strat/Tele bite into creamy British jangle, and `6.5–10.0` produces dark, smoky, vintage-recorded warmth. Also available as an extra smooth power-stage fizz-tamer on other models without disturbing preamp tone-stack brightness.
- **INTERDEPENDENCIES:** Primary high-frequency control whenever `DISTORT_BETA = 0` or `DISTORT_FBTYPE` selects a no-NFB circuit (`AC-30`, `NULL`) where `DISTORT_PRESENCE` cannot act via NFB. Operates independently of preamp `High Cut` (`DISTORT_HICUT` in the `preamp` split) and `Cab` block High Cut; requires `DISTORT_PAONOFF = ON`.

---

### Group C — Power Tubes, Bias, Phase Inverter & Grid Excursion (14 Controls)

#### `DISTORT_TUBETYPE` (Label: "Tubetype", pid=74) — enum (`26` options, parameter-level doc)
- **TECHNICAL:** Selects among `26` component-measured output-device models (`5881`, `6L6GB`, `EL34 MULL`, `EL84/6BQ5`, `6L6GC GE`, `6V6GT GE`, `KT66 GEN`, `KT88 GEN`, `6550 SVET`, `6973`, `6AQ5`, `300B`, `KT77 JJ`, `6CA7 JJ`, `6L6GC JJ`, `EL34 JJ`, `EL84 JJ`, `KT66 JJ`, `KT88 JJ`, `6CA7 AMP`, `EL34 SVET`, `6L6GC SVET`, `6V6GT TUNG`, `EL84 MULL`, `6550 TUNG`, and solid-state `TRANSISTOR`). Swaps virtual plate curves, transconductance, overload knee, grid-current conduction profile, and default plate impedance.
- **FUNCTIONAL:** Lets you "re-tube" any amp instantly without re-biasing on a bench. Swap `6L6GC` -> `EL34 MULL` in a Mesa/Fender for singing British upper-mid grind; drop `KT88 GEN` or `6550 SVET` into a Marshall or Recto for massive, tight low-end headroom on downtuned guitars; try `6V6GT` or `EL84 MULL` for juicy, compressed low-wattage bounce; pick `300B` for lush triode warmth or `TRANSISTOR` for crisp solid-state authority.
- **INTERDEPENDENCIES:** Changing `Tubetype` automatically updates dependent tube-physics parameters — specifically `DISTORT_DYNIMP` (Dynamic Damping / plate impedance) and model-associated clipping defaults (`DISTORT_PAHARDNESS`, `DISTORT_GRIDHARDNESS`) — and interacts closely with `DISTORT_BIAS`, `DISTORT_BIASTYPE`, `DISTORT_XFMATCH`, and `DISTORT_MASTER`. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_BIASTYPE` (Label: "Biastype", pid=97) — enum (`3` options)
- **TECHNICAL:** Configures the DC/AC biasing topology of the push-pull output tubes (`FIXED`, `SHARED CATHODE`, or `SPLIT CATHODE`), determining whether the tubes receive a stiff external negative grid voltage or self-bias through shared or individual cathode resistor/bypass-capacitor networks.
- **FUNCTIONAL:** Transforms the fundamental compression and dynamic feel of an amp's power stage — moving from tight, high-headroom American/Marshall punch (`FIXED`) to bouncy, blooming, organically compressed Class-A/Tweed squish (`SHARED CATHODE`) or independently damped boutique cathode response (`SPLIT CATHODE`).
- **INTERDEPENDENCIES:** Changes how `DISTORT_BIAS` operates (static grid bias in `FIXED` vs. virtual cathode resistance / self-bias point in cathode modes), and interacts heavily with `DISTORT_BIASX`, `DISTORT_BIASEXCURSION`, `DISTORT_PAOFFSET` (mismatched tubes interact differently across shared vs. split cathodes), and `DISTORT_SUPPLYSAG`. Requires `DISTORT_PAONOFF = ON`.
- **ENUM VALUES:**
  - `FIXED` (ordinal 0):
    - *Technical:* Grounds the power-tube cathodes directly and applies a regulated negative DC bias voltage to the control grids (standard Fender Blackface, Marshall Plexi/JCM800, Mesa, 5150, Soldano topology).
    - *Functional:* Choose for maximum clean headroom, tightest low-end tracking, punchiest transient attack, and crisp modern high-gain control with classic Class-AB crossover dynamics.
  - `SHARED CATHODE` (ordinal 1):
    - *Technical:* Routes both push-pull power tubes through a single shared cathode resistor and parallel bypass capacitor (classic Vox AC30, Fender 5E3 Tweed Deluxe, Matchless topology); opposing AC currents cancel until clipping breaks symmetry, causing dynamic cathode-voltage rise ("cathode squish").
    - *Functional:* Choose for chewy, touch-sensitive compression, singing harmonic bloom, and vintage Class-A/Tweed bounce that softens pick transients and sustains effortlessly.
  - `SPLIT CATHODE` (ordinal 2):
    - *Technical:* Gives each push-pull power tube (or pair side) its own independent cathode resistor/bypass network rather than a shared node, eliminating cross-tube cathode interaction and changing AC local degeneration and mismatch tolerance.
    - *Functional:* Choose for a middle ground between `FIXED` and `SHARED CATHODE` — retains organic self-biased warmth and compression while preserving tighter tracking, clearer note separation, and distinct asymmetric breakup when combined with `Paoffset`.

#### `DISTORT_BIAS` (Label: "Bias", pid=42) — cont `[0 .. 100 %]`, linear taper
- **TECHNICAL:** Sets the quiescent operating point (idle bias, `0` to `100 %`, linear taper) of the virtual power tubes — functioning as **Power Tube Grid Bias** in `FIXED` bias mode and as **Cathode Resistance** scaling on cathode-biased architectures. Sweeps push-pull operation along the continuum from cold **Class-B** (near cutoff) through **Class-AB** to hot **Class-A** conduction.
- **FUNCTIONAL:** Subtle adjustments dramatically shift feel and breakup texture. Lowering toward `15–35 %` ("cold bias") introduces edgy zero-crossing **crossover distortion** (raspy, raw grit on quiet notes and decaying sustain — a rumored vintage EVH/hot-rodded Plexi quirk) and stiffer punch. Standard Class-AB sits around `40–65 %`. Raising toward `75–100 %` ("hot bias" toward Class-A) eliminates crossover notch, warms and thickens mids, and creates smoother, earlier symmetrical compression.
- **INTERDEPENDENCIES:** Interpretation depends on `DISTORT_BIASTYPE` (`FIXED` grid bias vs. cathode resistance). Works directly with `DISTORT_BIASEXCURSION` (which dynamically pushes the bias colder during heavy peaks), `DISTORT_BIASX`, `DISTORT_PAOFFSET`, and `DISTORT_TUBETYPE`. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_BIASX` (Label: "Biasx", pid=138) — cont `[0 .. 100 %]`, linear taper
- **TECHNICAL:** Auxiliary Cygnus-era power-stage bias/crossover modulation control (`0` to `100 %`, linear taper) governing the intensity of secondary bias-point/cathode-squish dynamics across the power tubes when driven from idle toward overload.
- **FUNCTIONAL:** Auto-calibrated per `Amp Type` to match measured tube-stage dynamics. Lowering toward `0 %` locks power-tube bias behavior stiffer and cleaner with minimal dynamic crossover/squish movement (ideal for ultra-consistent modern rhythm precision); raising toward `60–100 %` increases tactile "give," organic warmth, and dynamic harmonic shift as chords bloom and decay.
- **INTERDEPENDENCIES:** Operates alongside `DISTORT_BIAS` (quiescent point), `DISTORT_BIASTYPE` (`FIXED` vs. `SHARED/SPLIT CATHODE`), `DISTORT_BIASEXCURSION` (grid-conduction droop), and `DISTORT_MASTER` (higher drive exposes more dynamic bias movement). Auto-set on `Amp Type` recall; requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_BIASEXCURSION` (Label: "Biasexcursion", pid=69) — cont `[0 .. 200 %]`, linear taper
- **TECHNICAL:** Scales how far the power-tube control-grid bias voltage dynamically droops (`0` to `200 %`, linear taper; `100 %` = authentic measured hardware value) when large positive signal swings drive the grids into conduction and charge the inter-stage coupling capacitors. Temporarily pushes Class-AB operation colder toward Class-B during heavy transients.
- **FUNCTIONAL:** Crucial for realistic "chewy," breathing tube-amp dynamics. At `0 %`, grid bias stays locked rigid — tighter and cleaner for surgical metal chugging, though slightly more sterile. Around `80–120 %` delivers authentic cranked-amp punch, harmonic bloom, and crunch. Pushing toward `150–200 %` exaggerates sag and can induce authentic **blocking distortion** (splatty, sputtering decay on heavy low-string hits).
- **INTERDEPENDENCIES:** Charge and discharge timing are governed directly by **`DISTORT_EXCURSIONTIME`** and **`DISTORT_RECOVERYTIME`** (which do nothing if `Biasexcursion = 0 %`). Triggered only when `DISTORT_MASTER` / `DISTORT_MVTRIM` drives the power-tube grids into conduction; interacts with `DISTORT_BIAS` and `DISTORT_GRIDHARDNESS`. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_EXCURSIONTIME` (Label: "Excursiontime", pid=70) — cont `[0.25 .. 25 ms]`, log taper
- **TECHNICAL:** Sets the charging RC time constant (`0.25` to `25 ms`, log taper) controlling how rapidly the virtual inter-stage coupling capacitors charge (and thus how quickly power-tube grid bias droops) once the power-tube grids begin conducting current.
- **FUNCTIONAL:** Acts like the "attack time" of power-tube grid-conduction compression. Faster settings (`0.25–2 ms`) clamp the bias shift almost instantaneously on hard pick attacks for a firmer, tighter bite; slower settings (`5–25 ms`) let more initial transient snap through before the bias shifts and compresses the note body.
- **INTERDEPENDENCIES:** Strictly gated by `DISTORT_BIASEXCURSION > 0 %` and grid-conduction drive (`DISTORT_MASTER`). Paired symmetrically with `DISTORT_RECOVERYTIME` (release time constant).

#### `DISTORT_RECOVERYTIME` (Label: "Recoverytime", pid=71) — cont `[0.5 .. 50 ms]`, log taper
- **TECHNICAL:** Sets the discharging/bleed RC time constant (`0.5` to `50 ms`, log taper) governing how fast excess charge bleeds off the power-tube coupling capacitors (through the grid-leak resistors) so the bias returns to its quiescent operating point after a heavy transient ends.
- **FUNCTIONAL:** Acts like the "release time" of power-tube bias shift and blocking distortion. Shorter recovery (`0.5–5 ms`) makes the amp rebound tightly and cleanly between staccato palm mutes; longer recovery (`15–50 ms`) holds the shifted bias longer, creating vintage blooming compression, sustained "muck," or classic tweed/Plexi sputter after big chords.
- **INTERDEPENDENCIES:** Strictly gated by `DISTORT_BIASEXCURSION > 0 %` and heavy power-stage drive (`DISTORT_MASTER`); works in tandem with `DISTORT_EXCURSIONTIME` and `DISTORT_BIAS`.

#### `DISTORT_PAHARDNESS` (Label: "Pahardness", pid=94) — cont `[2.5 .. 40]`, linear taper
- **TECHNICAL:** Controls the plate-saturation transfer-function sharpness / **knee voltage** of the virtual power tubes (`2.5` to `40`, linear taper). Higher values mathematically lower the knee voltage, producing a more abrupt transition from linear amplification into plate saturation; lower values raise the knee voltage for a softer, rounder clipping curve.
- **FUNCTIONAL:** Sculptor of power-amp "bite" versus "creaminess." Lower settings (`2.5–8`) produce spongy, round, liquid vintage compression; higher settings (`15–40`) deliver a sharper, tighter, more aggressive modern saturation edge with enhanced note articulation under gain.
- **INTERDEPENDENCIES:** Auto-loaded by `DISTORT_TYPE` and `DISTORT_TUBETYPE`. Perceived hardness is also strongly increased by `DISTORT_BETA` (higher NFB straightens the transfer curve and sharpens the clipping knee — lowering `Beta` softens effective hardness). Complements `DISTORT_GRIDHARDNESS` (which shapes grid-side rather than plate-side clipping). Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_PAOFFSET` (Label: "Paoffset", pid=104) — cont `[-1 .. 1]`, linear taper
- **TECHNICAL:** Models **Power Tube Mismatch** (`-1` to `1`, linear taper; `0` = perfectly matched push-pull pair), introducing deliberate gain/bias asymmetry between the positive and negative halves of the push-pull output stage.
- **FUNCTIONAL:** At `0.0`, symmetrical push-pull cancellation yields pure odd-order harmonics (cleanest, tightest modern tone). Offsetting away from zero (`±0.10` to `±0.40`) simulates aging or imperfectly matched tubes, injecting warm, musical **even-order harmonics** (2nd harmonic richness) and a slightly chewier breakup texture; extreme offsets (`±0.6` to `±1.0`) yield pronounced asymmetrical fuzz/compression.
- **INTERDEPENDENCIES:** Most audible when `DISTORT_MASTER` pushes the power tubes into saturation. Interacts with `DISTORT_BIASTYPE` (asymmetry behaves differently across `SHARED CATHODE` vs. `SPLIT CATHODE` / `FIXED`) and `DISTORT_BIAS`.

#### `DISTORT_GRIDHARDNESS` (Label: "Gridhardness", pid=109) — cont `[10 .. 100 %]`, linear taper
- **TECHNICAL:** Sets the **Power Tube Grid Clipping Hardness** (`10` to `100 %`, linear taper), modeling physical differences in control-grid conduction onset when the phase inverter drives power-tube grids positive past their bias threshold.
- **FUNCTIONAL:** Captures the subtle brand/construction differences between vintage NOS and modern power tubes. Lower values (`15–45 %`) emulate classic vintage European/NOS tubes (such as Mullard or Sylvania) whose grids clip softly and smoothly for warm, vocal overdrive; higher values (`65–100 %`) emulate stiffer modern/Russian/Chinese tube grids with snappier, edgier, more aggressive clipping attack.
- **INTERDEPENDENCIES:** Only audible when the power tubes are driven hard enough for grid conduction (`DISTORT_MASTER` + `DISTORT_XFMATCH` — lower `Xfmatch` makes grid/PI clipping happen earlier relative to plate clipping). Works alongside `DISTORT_PAHARDNESS`, `DISTORT_BIASEXCURSION`, and `DISTORT_TUBETYPE`.

#### `DISTORT_PI_RATIO` (Label: "PI Ratio", pid=44) — cont `[0 .. 1]`, linear taper
- **TECHNICAL:** Controls the **Phase Inverter Bias Shift / asymmetry ratio** (`0` to `1`, linear taper) governing the phase inverter's dynamic operating-point imbalance and asymmetric overload behavior when driven hard by the preamp/master stage.
- **FUNCTIONAL:** Captures the raw, fizzy, "spitty" phase-inverter overdrive characteristic of heavily pushed vintage and boutique amps (notably Trainwreck Express and cranked Plexis). Leave at model default for maximum historical authenticity; lower toward `0.0–0.25` to clean up spitty/raspy decay on palm mutes and sustain into a smoother, more modern polish; raise toward `0.6–1.0` to unleash unruly, touch-sensitive PI growl and harmonic complexity.
- **INTERDEPENDENCIES:** Works directly with `DISTORT_PIEXCURSION` (PI bias excursion magnitude), `DISTORT_MVPOSITION` (`POST-PI` drives the PI harder at low `Master`, exposing `PI Ratio` much earlier), and `DISTORT_XFMATCH` (lower `Xfmatch` pushes PI/grid clipping ahead of power-tube plate clipping). Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_PIEXCURSION` (Label: "Piexcursion", pid=120) — cont `[0 .. 200 %]`, linear taper
- **TECHNICAL:** Scales the dynamic **Phase Inverter Bias Excursion** (`0` to `200 %`, linear taper; `100 %` = authentic measured hardware value), controlling how much the phase inverter's bias point shifts dynamically when slammed into grid conduction and overload.
- **FUNCTIONAL:** Adds girth, harmonic grind, and breathing touch sensitivity as the phase inverter saturates. Dialing down (`0–50 %`) tightens tracking and removes phase-inverter fuzz/bloom on high-gain modern rhythms; leaving near `100 %` maintains blueprint realism; raising (`120–200 %`) intensifies vintage non-MV growl, compression, and expressive pick-attack bloom.
- **INTERDEPENDENCIES:** Coupled tightly with `DISTORT_PI_RATIO`, `DISTORT_MASTER`, `DISTORT_MVTRIM`, and `DISTORT_MVPOSITION` (`POST-PI` slams the PI regardless of low `Master`). Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_FEEDFWDFREQ1` (Label: "Feedfwdfreq 1", pid=73) — cont `[400 .. 40000 Hz]`, log taper
- **TECHNICAL:** Model-calibrated high-frequency pole (`400` to `40000 Hz`, log taper — extending to `40 kHz` to maintain accurate phase and harmonic behavior inside Fractal's oversampled Cygnus power-amp engine) governing primary upper-band feedforward/phase-compensation filtering in the phase-inverter/power-amp driver network.
- **FUNCTIONAL:** Automatically set per `Amp Type` to match real circuit inter-stage capacitance and ultrasonic phase stabilization; most players leave it at default. Lowering it (`1500–6000 Hz`) gently rounds off upper-harmonic fizz and softens pick-attack transients before/across the power stage; raising toward `20000–40000 Hz` maximizes airy harmonic extension and crisp edge.
- **INTERDEPENDENCIES:** Paired with `DISTORT_FEEDFWDFREQ2` as a dual-pole power-stage HF compensation network; interacts with `DISTORT_XFLPF` (output transformer HF roll-off), `DISTORT_BETA` (NFB loop phase stability and brightness), and `DISTORT_PAHICUT`. Auto-reset on `DISTORT_TYPE` change.

#### `DISTORT_FEEDFWDFREQ2` (Label: "Feedfwdfreq 2", pid=72) — cont `[400 .. 40000 Hz]`, log taper
- **TECHNICAL:** Companion secondary high-frequency pole (`400` to `40000 Hz`, log taper) to `DISTORT_FEEDFWDFREQ1` in the phase-inverter/power-amp driver network, shaping secondary ultrasonic roll-off, phase margin, and harmonic-band damping across the power stage.
- **FUNCTIONAL:** Auto-populated from each amp's circuit schematic and best kept at default unless performing deep amp-mod voicing. Lowering toward `2000–8000 Hz` smooths harsh upper-order overtones on bright cranked power sections; higher settings (`15000–40000 Hz`) keep transient harmonics open and immediate.
- **INTERDEPENDENCIES:** Cascades with `DISTORT_FEEDFWDFREQ1`, `DISTORT_XFLPF`, and the NFB network (`DISTORT_BETA`, `DISTORT_PRESENCE`); auto-resets when changing `DISTORT_TYPE`.

---

### Group D — Power Supply, Sag, Variac & Screen Grid (8 Controls)

#### `DISTORT_SUPPLYSAG` (Label: "Supply Sag", pid=29) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Models the internal source impedance of the virtual high-voltage power supply (`0` to `10`, linear taper — power transformer winding resistance + rectifier voltage drop). Higher values increase plate-voltage (`B+`) droop whenever the power tubes draw heavy peak current on loud attacks. *(In modern firmware, turning `Supply Sag` to `0` no longer turns off Power Amp Modeling — use `DISTORT_PAONOFF` instead.)*
- **FUNCTIONAL:** The primary "feel" and tactile compression knob of the power supply. Low values (`0.5–2.0`) model stiff solid-state silicon rectifiers with massive power transformers — instant, percussive pick attack and laser-tight low end for metal and crisp cleans. Mid values (`3.0–5.0`) replicate classic rock/vintage tube-rectifier bounce (`Plexi`, `Bassguy`, `Deluxe`). High values (`6.0–10.0`) yield heavily sagging, spongy, blooming vintage tweed compression (5E3 / starved tube rectifier) where notes swell smoothly after the pick transient.
- **INTERDEPENDENCIES:** **Strongly coupled to `DISTORT_MASTER`** — if the power amp isn't pushed enough to draw heavy current, `Supply Sag` has minimal audible effect. Speed of droop and recovery is governed by **`DISTORT_TIMECONST`** (`B+ Time Constant`); `AC` ripple/ghost-note behavior depends on **`DISTORT_SUPPLYTYPE`** and **`DISTORT_LINEFREQ`**; propagates to preamp stages when **`DISTORT_PRESAG = ON`**; intensified by lowering **`DISTORT_VARIAC`**.

#### `DISTORT_TIMECONST` (Label: "Timeconst", pid=41) — cont `[1 .. 100 ms]`, log taper
- **TECHNICAL:** Sets the **B+ Time Constant** (`1` to `100 ms`, log taper) — modeling the RC time constant of the power supply's main high-voltage filter capacitors (`B+` rail) controlling how rapidly plate voltage sags under load and recovers afterward.
- **FUNCTIONAL:** Shapes the rhythmic envelope of power-supply compression. Faster values (`4–15 ms`) make the amp sag quickly on pick attack for a bouncy, looser vintage feel — **caution:** setting `Timeconst` very low (`1–8 ms`) with `Supplytype = AC` and high power draw introduces authentic filter-cap ripple and audible **ghost notes** (intermodulation sub-tones beneath sustained high notes, like vintage cranked Marshalls with tired filter caps). Slower values (`25–80 ms`) tighten initial pick attack and delay compression for a stiffer, more aggressive feel.
- **INTERDEPENDENCIES:** Requires active `DISTORT_SUPPLYSAG > 0` and sufficient `DISTORT_MASTER` current draw to be clearly heard. Interacts directly with `DISTORT_SUPPLYTYPE` (`AC` vs. `DC`) and `DISTORT_LINEFREQ` to determine ghost-note intensity.

#### `DISTORT_SUPPLYTYPE` (Label: "Supplytype", pid=92) — enum (`2` options)
- **TECHNICAL:** Selects whether the virtual high-voltage B+ power supply models full-wave rectified **AC** mains with authentic power-supply voltage ripple or an idealized ripple-free **DC** rail (`AC` / `DC`).
- **FUNCTIONAL:** Authentic choice between vintage organic imperfection (`AC`, with subtle 100/120 Hz ripple modulation and cranked-amp ghost notes) and ultra-clean modern studio precision (`DC`, completely eliminating intermodulation ghost notes on heavily cranked high-gain or lead patches).
- **INTERDEPENDENCIES:** When `AC`, ripple frequency is set by `DISTORT_LINEFREQ` (`2 × Linefreq` for full-wave rectification) and ripple depth increases with low `DISTORT_TIMECONST`, higher `DISTORT_MASTER`, and `DISTORT_SUPPLYSAG`. Setting to `DC` renders `DISTORT_LINEFREQ` inactive.
- **ENUM VALUES:**
  - `AC` (ordinal 0):
    - *Technical:* Models full-wave rectification of an alternating-current mains waveform at `DISTORT_LINEFREQ`, generating authentic 2× line-frequency B+ voltage ripple (120 Hz at 60 Hz mains, 100 Hz at 50 Hz mains) that modulates the power tubes under heavy current draw.
    - *Functional:* Default authentic setting for real tube-amp character, imparting organic vintage richness and (at low `Timeconst` / high `Master`) authentic Plexi/Tweed "ghost notes."
  - `DC` (ordinal 1):
    - *Technical:* Models an idealized pure direct-current B+ power rail with zero AC rectification ripple while retaining dynamic B+ voltage sag (`Supply Sag` and `Timeconst`).
    - *Functional:* Choose to completely eliminate distracting ghost notes on cranked vintage amps, high-register sustained leads, or ultra-clean studio/modern metal presets without giving up power-supply sag.

#### `DISTORT_LINEFREQ` (Label: "Linefreq", pid=93) — cont `[30 .. 100 Hz]`, linear taper
- **TECHNICAL:** Sets the virtual AC mains frequency (`30` to `100 Hz`, linear taper) feeding the full-wave rectifier when `DISTORT_SUPPLYTYPE = AC`. Full-wave rectification produces B+ ripple at **twice** the line frequency (`120 Hz` for `60 Hz` North American mains; `100 Hz` for `50 Hz` European/UK/Australian mains).
- **FUNCTIONAL:** Set `60 Hz` for authentic North American amps (Fender, Mesa, Soldano, 5150) or `50 Hz` for authentic UK/European amps (Marshall, Vox, Hiwatt, Orange, Diezel). Changing between `50 Hz` and `60 Hz` shifts the pitch of power-supply ripple intermodulation ("ghost notes") when cranked; non-standard settings (`30–45 Hz` or `70–100 Hz`) allow creative tuning of ghost-note harmonic intervals.
- **INTERDEPENDENCIES:** **Strictly gated by `DISTORT_SUPPLYTYPE = AC`** — has zero effect when `Supplytype = DC`. Audibility scales with high `DISTORT_MASTER`, active `DISTORT_SUPPLYSAG`, and low `DISTORT_TIMECONST`.

#### `DISTORT_VARIAC` (Label: "Variac", pid=107) — cont `[50 .. 150 %]`, linear taper
- **TECHNICAL:** Models plugging the amplifier into a variable autotransformer (Variac), scaling virtual AC wall voltage from `50 %` (starved/browned-out ~60 V) to `150 %` (over-volted ~180 V; `100 %` = nominal mains). Unlike a physical Variac — which drops output volume drastically as voltage drops — Fractal's implementation automatically normalizes output loudness while authentically scaling internal plate/screen/bias voltages and headroom.
- **FUNCTIONAL:** One of the most iconic vintage/classic-rock feel controls. Lowering to **`70–85 %`** recreates Eddie Van Halen's famous ~90 V "Brown Sound" Plexi — lower headroom, earlier power-amp saturation, spongier sag, browner/warmer highs, and effortless singing sustain. Leaving at **`100 %`** is stock factory voltage. Raising to **`110–130 %`** stiffens the amp, increases clean headroom, sharpens transient snap, and tightens low end (without risking blowing virtual filter caps!).
- **INTERDEPENDENCIES:** Simultaneously scales headroom and sag behavior across the power section (`DISTORT_SUPPLYSAG`, `DISTORT_MASTER`) and, when `DISTORT_PRESAG = ON`, affects preamp plate voltage/headroom as well. Output level stays roughly compensated, though small tweaks to `DISTORT_LEVEL` may still be needed at extremes (`50 %` or `150 %`).

#### `DISTORT_PRESAG` (Label: "Presag", pid=102) — enum (`2` options)
- **TECHNICAL:** Controls whether the virtual preamp gain stages share the sagging B+ power-supply rail with the power amp (`ON`, integrated head/combo behavior) or run on isolated, stiff voltage rails (`OFF`, separate rack preamp + power amp behavior).
- **FUNCTIONAL:** Subtle yet tactile feel control. Turning `ON` makes heavy power-chord attacks slightly compress and warm up the preamp stages as well, yielding cohesive, vintage integrated-amp "glue" and touch sensitivity; turning `OFF` keeps preamp headroom and pick-attack sharpness completely unaffected by power-amp current draw.
- **INTERDEPENDENCIES:** Directly coupled to `DISTORT_SUPPLYSAG`, `DISTORT_TIMECONST`, `DISTORT_VARIAC`, and `DISTORT_MASTER` (higher power-stage current draw causes deeper preamp B+ droop when `Presag = ON`). Requires `DISTORT_PAONOFF = ON`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Decouples preamp plate-supply voltages from power-amp B+ droop, maintaining stiff, constant preamp headroom regardless of power-stage current draw.
    - *Functional:* Choose for tightest modern high-gain clarity, rack-preamp precision, or when you want power-amp sag without softening preamp pick attack.
  - `ON` (ordinal 1):
    - *Technical:* Connects preamp supply nodes through virtual decoupling RC stages to the main sagging B+ rail, faithfully modeling an integrated tube amp chassis where heavy output-stage draw gently sags preamp headroom too.
    - *Functional:* Choose for authentic vintage combo/head cohesiveness, blooming blues-rock sustain, and organic pick-hand touch sensitivity.

#### `DISTORT_SCREENFREQ` (Label: "Screenfreq", pid=58) — cont `[1 .. 100]`, log taper
- **TECHNICAL:** Sets the resonant/cutoff frequency (`1` to `100` Hz, log taper) of the virtual power-tube **screen-grid filter** network in pentode and beam-tetrode output tubes (`EL34`, `6L6`, `6V6`, `EL84`, `KT88`, etc.). Models how screen-grid voltage droops and filters dynamic screen current under heavy plate saturation.
- **FUNCTIONAL:** Fine-tunes deep power-amp compression and low-end bounce when pushing pentode/tetrode models hard. Lower settings (`5–20`) slow down screen-voltage response for smoother, thicker sag and compressed midrange bloom; higher settings (`40–100`) speed up screen tracking for firmer low-end punch and snappier transient bite under heavy drive.
- **INTERDEPENDENCIES:** Paired directly with `DISTORT_SCREENQ` (resonance/damping of the screen filter); primarily active when `DISTORT_MASTER` pushes pentode/tetrode `DISTORT_TUBETYPE` models into saturation (minimal effect on triode `300B` or `TRANSISTOR`, or at clean/low `Master` settings). Interacts with `DISTORT_SUPPLYSAG`.

#### `DISTORT_SCREENQ` (Label: "Screenq", pid=59) — cont `[0.1 .. 10]`, log taper
- **TECHNICAL:** Sets the resonance quality factor ($Q$, `0.1` to `10`, log taper) of the virtual power-tube **screen-grid filter** centered at `DISTORT_SCREENFREQ`, controlling the damping/peaking behavior of screen-grid supply droop and rebound.
- **FUNCTIONAL:** Auto-calibrated per amp model; subtle feel adjustment under cranked power-amp operation. Lower `Q` values (`0.3–1.0`) yield heavily damped, smooth screen compression; higher `Q` values (`2.0–6.0+`) create a livelier, more resonant dynamic rebound/bounce on sustained notes and heavy chord hits.
- **INTERDEPENDENCIES:** Directly coupled to `DISTORT_SCREENFREQ`, `DISTORT_MASTER`, `DISTORT_SUPPLYSAG`, and pentode/tetrode `DISTORT_TUBETYPE` choices. Requires `DISTORT_PAONOFF = ON`.

---

### Group E — Output Transformer & Dynamic Plate Impedance (5 Controls)

#### `DISTORT_XFHPF` (Label: "Xfhpf", pid=22) — cont `[5 .. 500 Hz]`, log taper
- **TECHNICAL:** Sets the **Transformer LF** low-frequency cutoff (`5` to `500 Hz`, log taper), physically modeling the primary inductance of the virtual output transformer (per Fractal FW 16.01+ release notes: *increasing* `Xfhpf` simulates a smaller, lower-inductance transformer with earlier bass roll-off; *decreasing* it simulates a larger, heavier-iron transformer with deeper sub-low extension).
- **FUNCTIONAL:** Shapes the foundational low-end weight and tightness of the power stage. Low settings (`10–30 Hz`) model oversized Hiwatt/Ampeg/Mesa iron for cavernous, authoritative bass; moderate vintage values (`40–90 Hz`) replicate classic Fender/Marshall iron that naturally trims sub-rumble; higher settings (`100–250+ Hz`) emulate tiny low-wattage combo transformers (`Champ`, `Princeton`, small Tweed), tightening flubby lows into woody, focused midrange punch.
- **INTERDEPENDENCIES:** Works directly with the speaker impedance load (`DISTORT_SPKRMODEL`, especially `Spkrlfreq`), `DISTORT_DEPTH`, and `DISTORT_XDRIVE` (smaller transformers with higher `Xfhpf` saturate low frequencies earlier). Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_XFLPF` (Label: "Xflpf", pid=23) — cont `[4000 .. 40000 Hz]`, log taper
- **TECHNICAL:** Sets the **Transformer HF** upper-frequency roll-off (`4000` to `40000 Hz`, log taper), modeling winding capacitance and leakage-inductance bandwidth limits of the virtual output transformer.
- **FUNCTIONAL:** Controls high-frequency polish and vintage warmth at the output transformer. Lower settings (`4000–8000 Hz`) emulate bandwidth-limited vintage iron, gently rounding harsh upper-harmonic fizz and bright brittle pickups; mid-to-high settings (`10000–20000 Hz`) represent modern wide-bandwidth transformers; settings up to `40000 Hz` open ultrasonic harmonic phase linearity for crisp hi-fi sparkle.
- **INTERDEPENDENCIES:** Interacts with `DISTORT_PRESENCE`, `DISTORT_PAHICUT`, `DISTORT_FEEDFWDFREQ1`/`2`, and `DISTORT_SPKRHFREQ`/`SPKRHFQ` (output-transformer capacitance resonates with speaker voice-coil inductance to shape upper-register brightness). Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_XFMATCH` (Label: "Xfmatch", pid=57) — cont `[0.5 .. 2]`, log taper
- **TECHNICAL:** Scales **Transformer Match** (`0.5` to `2`, log taper; `1.0` = nominal turns-ratio match) — adjusting the effective primary impedance (proportional to the square of the turns ratio) reflected to the power-tube plates by the output transformer. Shifts the onset balance between phase-inverter/grid clipping and power-tube plate clipping.
- **FUNCTIONAL:** One of the most musical advanced power-amp feel controls in the FM9:
  - **Lower values (`0.75–0.95`):** Lower reflected primary impedance — power tubes clip later so **phase-inverter and grid clipping dominate**, producing a more open, aggressive, raw, fast-attack distortion with sharper dynamics (modern punch).
  - **Nominal (`1.0`):** Balanced factory turns ratio where PI and power tubes clip near unison.
  - **Higher values (`1.10–1.50+`):** "Overmatched" transformer (a signature boutique trick of Ken Fischer's **Trainwreck** amps) — forces the **power tubes to saturate earlier** than the phase inverter, delivering thicker, creamier compression, singing violin-like sustain, and a softer, rounder clipping transition.
- **INTERDEPENDENCIES:** Strongly interacts with `DISTORT_MASTER` (needs power-stage drive to reveal clipping balance), `DISTORT_SPKRDCR` (which similarly alters speaker-side load ratio), `DISTORT_PI_RATIO`/`DISTORT_PIEXCURSION`, `DISTORT_GRIDHARDNESS`, and `DISTORT_PAHARDNESS`. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_XDRIVE` (Label: "Xdrive", pid=52) — cont `[0.01 .. 10]`, log taper
- **TECHNICAL:** Controls **Transformer Drive** (`0.01` to `10`, log taper), modeling magnetic core saturation (hysteresis/flux saturation) in the output transformer laminations under high signal flux — especially pronounced at low frequencies where magnetic flux density is highest.
- **FUNCTIONAL:** Higher values model smaller, undersized transformer cores that saturate easily; lower values (`0.01–0.5`) model massive, ultra-linear hi-fi iron. While raw transformer saturation sounds gritty on its own, modest increases (`1.2–3.0`) add authentic low-end hair, thick vintage body, and chewy, compressed "weight" to cranked Marshalls, Tweeds, and low-wattage combos; excessive values (`5.0–10.0`) create woolly, fuzzy low-end breakup.
- **INTERDEPENDENCIES:** Scales strongly with `DISTORT_MASTER` and low-frequency energy (`Bass`, `Depth`, `Spkrlfgain`); lowering `DISTORT_XFHPF` sends deeper lows into the core, increasing saturation. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_DYNIMP` (Label: "Dynimp", pid=101) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Controls **Dynamic Damping** (`0` to `10`, linear taper), modeling the dynamic plate-impedance characteristics of real power output tubes as plate current and voltage swing across the load line against the output transformer and reactive speaker load. *(Note: On FM9, `DISTORT_DYNPRES` and `DISTORT_DYNDEPTH` are hidden; `DISTORT_DYNIMP` is the exposed plate-impedance Dynamic Damping control.)*
- **FUNCTIONAL:** Shapes the three-dimensional "bloom," low-end tightness, and warm top-end compression that emerges as `Master` is pushed. Automatically calibrated whenever you select a `Power Tube Type`; raising it adds tighter bass tracking and firmer 3D focus under drive, while lowering it softens damping for a looser, warmer, slightly more vintage/spongey plate response.
- **INTERDEPENDENCIES:** **Auto-updated whenever `DISTORT_TUBETYPE` changes** — set `Tubetype` first before manually tweaking `Dynimp`. Interacts directly with `DISTORT_MASTER`, `DISTORT_BETA` (overall NFB damping), and `DISTORT_SPKRMODEL` (reactive speaker load). Requires `DISTORT_PAONOFF = ON`.

---

### Group F — Speaker Impedance Curve, Resonance & Electromechanical Dynamics (17 Controls)

#### `DISTORT_SPKRMODEL` (Label: "Speaker Impedance Curve", pid=134) — enum (`112` options, parameter-level doc)
- **TECHNICAL:** Selects one of `112` high-order measured **Speaker Impedance Curves (SICs)** (`Resistive Load`, `1x8 5F1 Tweed` through `4x12 Basketweave T1511`, including open-back combos, closed-back 4x12s, bass cabs, and 5 reactive load boxes). Defines the complex frequency-dependent impedance $Z(f)$ presented to the virtual output transformer secondary — including the fundamental cabinet/driver LF resonance peak(s) and high-frequency semi-inductive voice-coil rise.
- **FUNCTIONAL:** Arguably the single highest-impact "secret weapon" on the Speaker page. Because tube amps are imperfect voltage sources, swapping the impedance curve dramatically transforms bass weight, midrange scoop/focus, upper-mid bite, and tactile pick feel *independently* of the Cab IR. Match it to your Cab/Dyna-Cab for authenticity (`4x12 Recto Straight` for tight scooped metal punch, `4x12 Brit Greenback` for woody mid-bark, `2x12 Class-A 30W` for open chime, `1x12 Deluxe Verb` for springy open-back warmth), or intentionally mismatch curves to reshape feel without altering your favorite mic'd IR. Select `Resistive Load` for a completely flat non-reactive reference.
- **INTERDEPENDENCIES:** **Automatically overridden by `DISTORT_AUTO_SPKR_Z = ON`** when a Dyna-Cab is loaded in the associated `Cab` block — turn `Auto Spkr Z = OFF` to select curves manually. Resets to a matched default when changing `DISTORT_TYPE`. Curve intensity is scaled by `DISTORT_CABRESONANCE` (`0–200 %`), fine-tuned by `Spkrlfreq`/`Spkrlfgain`/`Spkrlfq` and `Spkrhfreq`/`Spkrhfgain`/`Spkrhfq`, and its audible influence increases strongly as `DISTORT_BETA` (NFB) decreases. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_AUTO_SPKR_Z` (Label: "Auto Spkr Z", pid=145) — enum (`2` options)
- **TECHNICAL:** **Auto Dyna-Cab Impedance** switch (`OFF` / `ON`, introduced alongside Fractal Dyna-Cabs and expanded with FW 13.00's additional Dyna-Cabs). Links the Amp block's `Speaker Impedance Curve` (`DISTORT_SPKRMODEL`) dynamically to the Dyna-Cab selected in the corresponding `Cab` block (`Amp 1` -> `Cab 1`, `Amp 2` -> `Cab 2`, or both Amps -> `Cab 1` when only one Cab block exists).
- **FUNCTIONAL:** Leave `ON` whenever building presets with Dyna-Cabs so switching cabinets automatically updates the virtual power amp's electrical load to match the physical enclosure's measured impedance curve. Turn `OFF` when using Legacy User/Factory IRs (where Dyna-Cab metadata isn't active), when intentionally pairing a custom impedance curve with a Dyna-Cab for artistic feel-shaping, or when running into a real physical cabinet.
- **INTERDEPENDENCIES:** Directly drives `DISTORT_SPKRMODEL` (locking/updating it whenever the paired Cab block's Dyna-Cab changes). Has no effect on Legacy-mode Cab blocks or when `DISTORT_PAONOFF = OFF`.
- **ENUM VALUES:**
  - `OFF` (ordinal 0):
    - *Technical:* Decouples `DISTORT_SPKRMODEL` from the Cab block's Dyna-Cab selection so the manually chosen (or amp-default) Speaker Impedance Curve remains fixed.
    - *Functional:* Choose when using Legacy IRs, intentionally mixing a different impedance curve for feel (e.g., `4x12 5153` curve with a `1x12` cab), or running into a physical guitar cabinet.
  - `ON` (ordinal 1):
    - *Technical:* Automatically tracks the active Dyna-Cab in the linked Cab block and loads its measured matching `Speaker Impedance Curve` in the Amp block.
    - *Functional:* Default workflow for Dyna-Cab presets — guarantees physically authentic amp-to-cabinet electrical interaction with zero manual cross-referencing.

#### `DISTORT_CABRESONANCE` (Label: "Cabresonance", pid=135) — cont `[0 .. 200 %]`, linear taper
- **TECHNICAL:** Global scaling multiplier (`0` to `200 %`, linear taper; nominal `100 %`) controlling the overall peak magnitude of the selected `Speaker Impedance Curve`'s resonant interaction with the virtual power amp.
- **FUNCTIONAL:** Fast macro depth control for how strongly the cabinet's electrical impedance peaks color your tone. At `100 %`, delivers measured physical-cabinet accuracy. Lowering (`40–80 %`) tames boomy proximity buildup, tightens open-back cabs, or avoids double-resonance when feeding a neutral power amp into a real guitar cabinet; `0 %` flattens the impedance resonance completely. Raising (`110–150 %`) injects bold, lively "amp-in-the-room" punch and low-end bounce at quiet bedroom/headphone volumes.
- **INTERDEPENDENCIES:** Scales the curve selected by `DISTORT_SPKRMODEL` (and custom adjustments on `Spkrlfgain` / `Spkrhfgain`). Amplified when `DISTORT_BETA` (NFB) is low, and diminished when `Beta` is high; requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_SPKRLFREQ` (Label: "Spkrlfreq", pid=33) — cont `[40 .. 400 Hz]`, log taper
- **TECHNICAL:** Sets the **Low Frequency Resonance** center frequency ($F_s$, `40` to `400 Hz`, log taper) of the virtual speaker/enclosure's fundamental mechanical/electrical impedance peak.
- **FUNCTIONAL:** Moves the exact pitch of the cabinet's low-end thump and resonance. Typical guitar cabinets peak around **`75–125 Hz`** (deep oversized 4x12s ~`75–95 Hz`, classic Marshall 4x12s ~`95–115 Hz`, compact open-back 1x12s ~`100–130 Hz`; bass cabs lower at `45–75 Hz`). Shifting `Spkrlfreq` slightly lets you tune palm-mute resonance to lock with drop-C/7-string tunings or move low-end energy out of a bass guitar's fundamental pocket.
- **INTERDEPENDENCIES:** Auto-populated by `DISTORT_SPKRMODEL` (`Speaker Impedance Curve`). Peak height is controlled by `DISTORT_SPKRLFGAIN` (and scaled by `DISTORT_CABRESONANCE`), peak sharpness by `DISTORT_SPKRLFQ`, and low-end boost reinforced when aligned with `DISTORT_DEPTHFREQ`.

#### `DISTORT_SPKRLFGAIN` (Label: "Spkrlfgain", pid=34) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Controls the amplitude/height (`0` to `10`, linear taper) of the low-frequency speaker impedance resonance peak centered at `DISTORT_SPKRLFREQ`.
- **FUNCTIONAL:** Directly adjusts how much low-end "push," girth, and thump the power amp develops at the cabinet's resonant frequency. Reducing it (`1.5–3.5`) tightens boomy cabinets or flubby drop-tuned chugs without thinning out preamp tone; raising it (`5.0–7.5`) restores chest-thumping closed-back weight on bright single-coil amps or thin monitors; `0.0` eliminates the LF impedance peak entirely.
- **INTERDEPENDENCIES:** Auto-set by `DISTORT_SPKRMODEL`; frequency set by `DISTORT_SPKRLFREQ`, bandwidth by `DISTORT_SPKRLFQ`, macro-scaled by `DISTORT_CABRESONANCE`. Audible strength increases dramatically at low `DISTORT_BETA` (NFB) and interacts with `DISTORT_DEPTH` and `DISTORT_SPKRTHUMP`.

#### `DISTORT_SPKRLFQ` (Label: "Spkrlfq", pid=47) — cont `[0.1 .. 10]`, log taper
- **TECHNICAL:** Sets the quality factor ($Q$ / bandwidth sharpness, `0.1` to `10`, log taper) of the speaker's low-frequency impedance resonance peak at `DISTORT_SPKRLFREQ`.
- **FUNCTIONAL:** Controls whether cabinet bass resonance feels broad and woody or focused and punchy. Lower `Q` (`0.5–1.5`) spreads warmth broadly across the low end (open-back combo character); moderate-to-high `Q` (`2.0–5.0`) creates a tight, focused, percussive "thunk" right at `Spkrlfreq` (classic sealed closed-back 4x12 punch); extreme `Q` (`6.0–10.0`) can cause one-note boominess if a guitar note lands directly on `Spkrlfreq`.
- **INTERDEPENDENCIES:** Auto-set by `DISTORT_SPKRMODEL`; only audible when `DISTORT_SPKRLFGAIN > 0` and `DISTORT_CABRESONANCE > 0 %`.

#### `DISTORT_SPKRHFREQ` (Label: "Spkrhfreq", pid=49) — cont `[400 .. 4000 Hz]`, log taper
- **TECHNICAL:** Sets the corner/transition frequency (`400` to `4000 Hz`, log taper) where the speaker voice coil's semi-inductive impedance rise (and its resonance with output-transformer capacitance) begins elevating high-frequency impedance.
- **FUNCTIONAL:** Tunes where upper-mid presence and treble sheen lift off in the power amp. Lower values (`600–1100 Hz`) bring forward aggressive upper-mid grind and brighter overall presence; typical guitar speakers sit around **`1000–2000 Hz`**; higher values (`2200–4000 Hz`) keep midrange flat and warmer while reserving inductive lift solely for airy top-end shimmer.
- **INTERDEPENDENCIES:** Auto-populated by `DISTORT_SPKRMODEL`. Magnitude controlled by `DISTORT_SPKRHFGAIN`, steepness/inductive slope by `DISTORT_SPKRHFQ`, and high-frequency damping governed by `DISTORT_BETA`, `DISTORT_PRESENCE`, and `DISTORT_XFLPF`.

#### `DISTORT_SPKRHFGAIN` (Label: "Spkrhfgain", pid=50) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Controls the magnitude (`0` to `10`, linear taper) of the virtual speaker's high-frequency voice-coil inductive impedance rise above `DISTORT_SPKRHFREQ`.
- **FUNCTIONAL:** Sculptor of power-amp top-end liveliness, pick-attack snap, and midrange scoop. Lower settings (`1.0–3.0`) simulate low-inductance speakers with warm, vocal midrange prominence and smooth, dark highs; higher settings (`5.0–8.5`) simulate strongly inductive drivers with crisp, open highs, biting pick attack, and a slightly more scooped, hi-fi contour.
- **INTERDEPENDENCIES:** Auto-set by `DISTORT_SPKRMODEL`; transition frequency controlled by `DISTORT_SPKRHFREQ` and slope by `DISTORT_SPKRHFQ`. Stronger effect at lower `DISTORT_BETA` (NFB); interacts with `DISTORT_PRESENCE` and `DISTORT_PAHICUT`.

#### `DISTORT_SPKRHFQ` (Label: "Spkrhfq", pid=106) — cont `[1 .. 10]`, log taper
- **TECHNICAL:** Sets the **High Frequency Slope** / Q (`1` to `10`, log taper) governing the steepness and semi-inductive eddy-current contour of the speaker's rising high-frequency impedance curve above `DISTORT_SPKRHFREQ`.
- **FUNCTIONAL:** Shapes the character of treble brightness and fizz. Lower values (`1.5–3.5`) yield a gentler, less-inductive curve that emphasizes warm midrange body; higher values (`4.5–8.0+`) produce a steeper inductive slope that accentuates crisp high-frequency shimmer, sparkle, and perceived midrange scoop (classic British Greenback/V30 upper-harmonic lift).
- **INTERDEPENDENCIES:** Auto-set by `DISTORT_SPKRMODEL`; works directly with `DISTORT_SPKRHFREQ` and `DISTORT_SPKRHFGAIN`, and becomes noticeably more pronounced on low/zero-NFB (`DISTORT_BETA`) amps.

#### `DISTORT_SPKRDCR` (Label: "Spkrdcr", pid=133) — cont `[0.5 .. 2]`, log taper
- **TECHNICAL:** Controls the virtual speaker voice-coil **DC Resistance / Speaker Impedance scaling ratio** (`0.5` to `2`, log taper; `1.0` = matched nominal speaker DCR, e.g., ~6.7 Ω on an 8 Ω speaker). Models impedance tap matching or intentional amp-to-cabinet load mismatches (e.g., `0.5` = half nominal impedance, like an 8 Ω cab on a 16 Ω tap; `2.0` = double nominal impedance, like a 16 Ω cab on an 8 Ω tap).
- **FUNCTIONAL:** Lets you recreate legendary vintage speaker-mismatch studio tricks (like Eddie Van Halen or Joe Walsh intentionally mismatching cabinet ohms on a Marshall/Fender output tap) safely without risking virtual transformer flyback damage. Lowering toward `0.5–0.8` lowers reflected impedance for a more open, tighter, slightly edgier feel; raising toward `1.3–2.0` increases damping load and induces earlier, thicker, more compressed power-tube breakup and warmth.
- **INTERDEPENDENCIES:** Functionally complements `DISTORT_XFMATCH` (transformer primary turns-ratio matching) from the speaker side of the output transformer; alters effective damping in combination with `DISTORT_BETA` and `DISTORT_SPKRMODEL`. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_SPKRDRIVE` (Label: "Speaker Drive", pid=56) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Models frequency-dependent mechanical/magnetic **cone and voice-coil distortion** (`0` to `10`, linear taper) generated when a physical loudspeaker is driven past its linear excursion threshold. Breakup transfer curve is selected by `DISTORT_SPKRBREAKUP`.
- **FUNCTIONAL:** Adds authentic pushed-speaker grit, ragged harmonic edge, and gentle upper-end smoothing that makes FRFR/direct rigs feel like a mic'd cabinet working hard. Keep at **`0.0`** when playing through a real guitar cab (or for pristine studio cleans). Use **`0.5–2.5`** for organic vintage edge-of-breakup warmth and smoothed treble fizz; **`3.0–5.0`** for ragged, pushed 1x12 Tweed/Greenback snarl; above **`6.0`**, speaker cone breakup becomes deliberately woolly, "flubby," and farty like a small combo blown wide open.
- **INTERDEPENDENCIES:** **Gates `DISTORT_SPKRBREAKUP`** (`Spkrbreakup` has zero audible effect when `Speaker Drive = 0.0`). Driven proportionally by `DISTORT_MASTER` (higher power-amp output pushes the virtual speaker harder). Set to `0.0` when using a physical guitar cabinet.

#### `DISTORT_SPKRBREAKUP` (Label: "Spkrbreakup", pid=141) — enum (`3` options)
- **TECHNICAL:** Selects the non-linear distortion transfer curve (`SOFT`, `MEDIUM`, or `HARD`) applied by the virtual speaker breakup algorithm when `DISTORT_SPKRDRIVE > 0`.
- **FUNCTIONAL:** Lets you tailor the flavor of cone/magnetic speaker saturation from silky vintage Alnico compression (`SOFT`) through balanced classic ceramic warmth (`MEDIUM`) to aggressive, gritty modern/overdriven cone bark (`HARD`).
- **INTERDEPENDENCIES:** **Strictly gated by `DISTORT_SPKRDRIVE > 0`** — completely inaudible when `Speaker Drive = 0.0`. Driven by `DISTORT_MASTER` output level; set `Speaker Drive = 0` when using a physical guitar cabinet.
- **ENUM VALUES:**
  - `SOFT` (ordinal 0):
    - *Technical:* Smooth, gradual soft-clipping cone/motor saturation curve with gentle high-order harmonic generation and rounder dynamic compression.
    - *Functional:* Choose for vintage Alnico Blue, worn-in Greenback, and smooth blues/classic-rock warmth where speaker drive should thicken and sweeten highs without adding raspy grit.
  - `MEDIUM` (ordinal 1):
    - *Technical:* Balanced mid-knee speaker saturation profile (factory default) modeling standard ceramic guitar loudspeaker excursion non-linearity.
    - *Functional:* Default all-purpose setting for classic rock, Vox/Marshall crunch, and natural FRFR cabinet realism.
  - `HARD` (ordinal 2):
    - *Technical:* Sharper-knee, higher-harmonic speaker distortion curve simulating stiff-cone breakup or aggressively overdriven voice-coil edge.
    - *Functional:* Choose for raw garage rock, punk, gritty tweed overdrive, or aggressive vintage leads that need assertive, cutting speaker snarl.

#### `DISTORT_SPKRTHUMP` (Label: "Speaker Thump", pid=142) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Models the dynamic, non-linear sub-low frequency excursion "kick" (`0` to `10`, linear taper; added in Axe-Fx III FW 20.01 and refined in FW 21.02 / 23.03) produced by a physical guitar speaker cone moving air at high power. A value of **`5.0`** mathematically corresponds to an amplifier driving a speaker matched to its exact wattage rating (e.g., 100 W head into a 100 W cab), while lower defaults (`1.5–2.5`) represent a conservative headroom mismatch (e.g., lower-wattage amp into higher-rated speakers).
- **FUNCTIONAL:** Restores the physical, chest-felt low-end bounce of standing in front of a cranked cabinet when monitoring via FRFR, studio monitors, or IEMs. Use **`1.5–3.5`** for realistic punch and palm-mute weight; **`4.0–5.5`** for big, physical cranked-stack feel at quiet home volumes; avoid cranking past `6.0` on headphones or small monitors because sub-low "flub" can easily overload live FOH subwoofers. Set to **`0.0`** when running into a physical guitar cabinet.
- **INTERDEPENDENCIES:** Scales dynamically with `DISTORT_MASTER` output power and low-frequency content (`Bass`, `Depth`, `Spkrlfgain`); works alongside `DISTORT_MOTORDRIVE` (Speaker Compression) and `DISTORT_SPKRDYNAMICS` (Speaker Compliance) to complete the FRFR "amp-in-the-room" feel. Set to `0.0` with a real cab.

#### `DISTORT_SPKRDYNAMICS` (Label: "Spkrdynamics", pid=131) — cont `[0 .. 100 %]`, linear taper
- **TECHNICAL:** Controls **Speaker Compliance** (`0` to `100 %`, linear taper; default `50 %`, introduced in Ares 2.00 and refined through modern Cygnus firmware) — modeling the non-linear mechanical stiffness of a speaker's spider and surround suspension as cone excursion increases, which dynamically alters the mechanical-to-electrical impedance seen by the power amp.
- **FUNCTIONAL:** Shapes the dynamic mechanical "give" of the virtual speaker under heavy attack. Leaving at **`50 %`** provides standard guitar-speaker suspension feel; lowering (`0–30 %`) models ultra-stiff high-power drivers (EV12L / modern metal precision) with rigid low-end attack; raising (`65–100 %`) models looser, broken-in vintage paper-cone surrounds with softer, bouncier low-end compression. Set to **`0 %`** when using a real guitar cabinet.
- **INTERDEPENDENCIES:** Interacts closely with `DISTORT_SPKRTHUMP`, `DISTORT_SPKRDRIVE`, `DISTORT_MOTORDRIVE` (Speaker Compression), and `DISTORT_MASTER`. Requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_MOTORDRIVE` (Label: "Motordrive", pid=121) — cont `[0 .. 10]`, linear taper
- **TECHNICAL:** Controls **Speaker Compression** (`0` to `10`, linear taper — retaining its legacy internal symbol `DISTORT_MOTORDRIVE` from the Axe-Fx II *Motor Drive* parameter, upgraded to Fractal's modern thermal **Speaker Compression** algorithm). Models dynamic power compression caused by voice-coil heating under heavy power (real guitar speakers compress `3–6 dB` as voice-coil temperature raises resistance and lowers sensitivity).
- **FUNCTIONAL:** Famously dubbed the **"chunka-chunka" parameter** by Fractal users. Rounds sharp pick transients, glues palm-muted chugs into chewy, tactile punch, and adds natural sustain without needing a separate Compressor block. Factory defaults typically deliver ~`2–3 dB` of realistic compression (`1.5–3.5`); raising to `4.0–6.0` recreates a heavily pushed 25 W Greenback cab working at full tilt; **always set to `0.0`** when running the FM9 into a physical guitar cabinet so you don't double-compress with the real voice coil.
- **INTERDEPENDENCIES:** Thermal attack/release speed is governed by **`DISTORT_MDTIME`** (`Speaker Time Constant`, which does nothing if `Motordrive = 0.0`). Scales directly with `DISTORT_MASTER`, `DISTORT_DEPTH`, and `DISTORT_PRESENCE` power delivery; requires `DISTORT_PAONOFF = ON`.

#### `DISTORT_MDTIME` (Label: "Mdtime", pid=122) — cont `[100 .. 10000 ms]`, log taper
- **TECHNICAL:** Sets the **Speaker Time Constant** (`100` to `10000 ms`, log taper — internal symbol `DISTORT_MDTIME`, formerly *Motor Drive Time Constant*), modeling the thermal heating and cooling time constant of the virtual speaker's voice coil inside the magnetic gap.
- **FUNCTIONAL:** Governs the attack and release speed of `Speaker Compression` (`DISTORT_MOTORDRIVE`). Shorter values (`100–600 ms`) simulate lightweight, small voice coils that heat up and cool down rapidly, producing lively, pumping per-chord compression and quick recovery between staccato riffs; longer values (`1500–10000 ms`) simulate heavy, high-thermal-mass voice coils (like EV12L or 100 W drivers) whose compression builds gradually across sustained phrases and holds steady without pumping.
- **INTERDEPENDENCIES:** **Strictly gated by `DISTORT_MOTORDRIVE > 0.0`** — completely inaudible when `Speaker Compression` (`Motordrive`) is `0.0`. Requires `DISTORT_PAONOFF = ON`.

---

## 4. Interactions Summary

1. **The Power-Stage Drive Cascade (`Master` × `Mvtrim` × `Globalmaster` × `Level`):**
   - `Master` (scaled by `Mvtrim`, and cascaded with `Globalmaster` on dual-master amps like `JS410`/`TX Star`) sets the actual power delivered through the phase inverter, power tubes, output transformer, power supply, and virtual speaker.
   - `Supply Sag`, `Biasexcursion`, `Piexcursion`, `Xdrive`, `Speaker Drive`, `Speaker Thump`, `Spkrdynamics`, and `Motordrive` all remain subtle or dormant at low `Master` and awaken progressively as `Master` rises.
   - **Rule:** Always compensate preset/scene volume changes via Amp `Level` (`DISTORT_LEVEL`), never `Master`.
2. **The Negative Feedback Gate (`Beta` × `Fbtype` × `Presence`/`Depth` × `Hi Cut` × `NFB Compensation` × `Speaker Impedance Curve`):**
   - Raising `Beta` (NFB) tightens bass, sharpens the clipping knee, activates/strengthens `Presence` and `Depth`, and *dampens* the tonal coloration of `Speaker Impedance Curve`.
   - Dropping `Beta` to `0.0` (or using a no-NFB Class-A topology like `AC-30` / `NULL`) disables `Depth` and NFB-loop `Presence`, hands top-end control to `Hi Cut` (`DISTORT_PAHICUT`), and unleashes the full peaks and valleys of `Speaker Impedance Curve`.
   - Keeping `NFB Compensation = ON` holds Amp block output volume constant across `Beta` tweaks without altering tone.
   - Choosing `Mvposition = POST-PI` places `Master` inside the NFB loop, weakening `Presence` and `Depth` as `Master` is lowered while letting the phase inverter clip early.
3. **Tube Physics & Bias Triangle (`Tubetype` × `Dynimp` × `Biastype` × `Bias`/`Biasx` × `Biasexcursion`/`Excursiontime`/`Recoverytime` × `Xfmatch`):**
   - Switching `Tubetype` auto-updates `Dynimp` (Dynamic Damping) and clipping defaults.
   - `Biastype` shifts between stiff `FIXED` bias (where `Bias` = grid bias) and squishy `SHARED CATHODE` / `SPLIT CATHODE` self-biasing (where `Bias` = cathode resistance).
   - `Xfmatch` tilts whether the phase inverter/grids (`< 1.0`, exposing `PI Ratio`, `Piexcursion`, `Gridhardness`) or the power-tube plates (`> 1.0`, Trainwreck-style compression, exposing `Pahardness`) clip first.
4. **Power Supply & Ghost-Note Loop (`Supplytype` × `Linefreq` × `Supply Sag` × `Timeconst` × `Variac` × `Presag`):**
   - `Supplytype = AC` + `Linefreq` (`50`/`60 Hz`) + high `Master` + low `Timeconst` (`< 10 ms`) + active `Supply Sag` generates authentic 100/120 Hz full-wave ripple and vintage "ghost notes." Switching `Supplytype = DC` removes ghost notes cleanly while keeping dynamic B+ sag.
   - Lowering `Variac` (`70–85 %`) lowers headroom and intensifies sag across the power section (and the preamp too when `Presag = ON`) while keeping output volume normalized.
5. **Dyna-Cab & Real-Cab Discipline (`Paonoff` × `Auto Spkr Z` × `Speaker Impedance Curve` × `Cabresonance` × `Motordrive`/`Speaker Drive`/`Speaker Thump`/`Spkrdynamics`):**
   - `Auto Spkr Z = ON` automatically pairs `Speaker Impedance Curve` with your Dyna-Cab; set `OFF` to pick curves manually or use Legacy IRs.
   - With a **real tube power amp + real cab**, set `Paonoff = OFF` and bypass the `Cab` block.
   - With a **flat solid-state power amp + real cab**, keep `Paonoff = ON`, bypass the `Cab` block, set `Auto Spkr Z = OFF`, and zero out `Motordrive`, `Speaker Drive`, `Speaker Thump`, and `Spkrdynamics` so physical speaker mechanics aren't doubled.

---

## 5. Recipes (Concrete FW 13.00 Settings)

### Recipe 1: Cranked Non-MV Plexi "Brown Sound" Variac Sag (FRFR / Direct)
- **Target Sound:** Spongy, singing late-1970s EVH-inspired 100 W Plexi crunch with rich power-tube compression, warm highs, and organic Greenback speaker give.
- **Settings:**
  ```text
  Paonoff = ON
  Master = 9.0
  Variac = 75 %
  Supply Sag = 4.5
  Timeconst = 18 ms
  Supplytype = AC
  Linefreq = 60 Hz
  Presag = ON
  Tubetype = 6CA7 AMP
  Beta = 3.5
  NFB Compensation = ON
  Xfmatch = 1.15
  Xdrive = 1.80
  Speaker Impedance Curve = 4x12 Brit Greenback
  Auto Spkr Z = OFF
  Speaker Thump = 3.0
  Speaker Drive = 1.5
  Spkrbreakup = SOFT
  Motordrive = 2.5
  Mdtime = 1000 ms
  ```
- **Why It Works:** Starving `Variac` to `75 %` (~90 V wall voltage) with `Master = 9.0` and `Supply Sag = 4.5` drops headroom into liquid compression while `6CA7 AMP` tubes and slightly overmatched `Xfmatch = 1.15` thicken sustain; soft Greenback speaker drive and `Motordrive` (`Speaker Compression`) smooth brittle highs into classic recorded warmth (match preset loudness with Amp `Level`).

### Recipe 2: Razor-Tight Modern High-Gain Chug (5153 / Recto / Mark / Tightened Brit 800)
- **Target Sound:** Articulated, fast-tracking modern metal rhythm with zero low-end flub or ghost-note mud on 6-, 7-, or 8-string drop tunings.
- **Settings:**
  ```text
  Paonoff = ON
  Master = 3.2
  Beta = 5.8
  NFB Compensation = ON
  Depth = 2.5
  Depthfreq = 95 Hz
  Presence = 5.5
  Supply Sag = 1.5
  Timeconst = 45 ms
  Supplytype = DC
  Presag = OFF
  Xfmatch = 0.90
  Xfhpf = 45 Hz
  Biasexcursion = 60 %
  Piexcursion = 50 %
  Speaker Impedance Curve = 4x12 Recto Straight
  Cabresonance = 95 %
  Speaker Thump = 2.0
  Motordrive = 1.5
  Speaker Drive = 0.0
  ```
- **Why It Works:** Keeping `Master` in the `2.5–4.5` modern sweet spot prevents power-tube bass bloom, while higher `Beta` (`5.8`), stiff `DC` supply (`Supply Sag = 1.5`, `Presag = OFF`), and slightly under-matched `Xfmatch = 0.90` tighten transient recovery and eliminate ghost-note ripple; `NFB Compensation = ON` keeps leveling consistent while dialing tightness.

### Recipe 3: Class-A No-NFB British Chime & Edge-of-Breakup (`Class-A 30W` / `AC-20`)
- **Target Sound:** Touch-sensitive, jangly Vox/Morgan-style Class-A sparkle that blooms effortlessly from sparkling clean to chewy crunch on pick attack.
- **Settings:**
  ```text
  Paonoff = ON
  Master = 9.5
  Beta = 0.0
  Fbtype = AC-30
  Hi Cut = 3.8
  Tubetype = EL84 MULL
  Biastype = SHARED CATHODE
  Supply Sag = 5.0
  Timeconst = 15 ms
  Supplytype = AC
  Linefreq = 50 Hz
  Speaker Impedance Curve = 2x12 Class-A 30W
  Speaker Drive = 1.8
  Spkrbreakup = MEDIUM
  Speaker Thump = 2.5
  Motordrive = 2.0
  ```
- **Why It Works:** With `Beta = 0.0` (`AC-30` no-NFB topology), `Presence` and `Depth` are bypassed and `Hi Cut = 3.8` authentically tames upper-register sparkle like a physical Vox Tone Cut knob, while `SHARED CATHODE` EL84 bias and full un-damped `2x12 Class-A 30W` speaker impedance peaks deliver signature glassy bloom and touch-reactive compression.

### Recipe 4: Trainwreck Express Singing Overmatched Sustain
- **Target Sound:** Hyper-touch-sensitive boutique rock lead that goes from glassy clean on guitar-volume roll-off to violin-like harmonic sustain without excessive fizz.
- **Settings:**
  ```text
  Paonoff = ON
  Master = 8.0
  Xfmatch = 1.35
  Xdrive = 2.00
  PI Ratio = 0.35
  Piexcursion = 85 %
  Biasexcursion = 110 %
  Excursiontime = 2.0 ms
  Recoverytime = 12 ms
  Supply Sag = 4.0
  Presag = ON
  Beta = 2.5
  NFB Compensation = ON
  Speaker Impedance Curve = 4x12 Brit TV
  ```
- **Why It Works:** Raising `Xfmatch` to `1.35` replicates Ken Fischer's overmatched output transformer so the power tubes saturate smoothly ahead of the phase inverter, while pulling `PI Ratio` down to `0.35` tames harsh blocking "spit" on note decay without sacrificing breathing `Biasexcursion` bloom.

### Recipe 5: Lar/Mar PPIMV (Post-Phase-Inverter Master Volume) Mod
- **Target Sound:** Raw, chewy phase-inverter crunch and gritty classic-rock bite on a Plexi or Vintage Marshall at controlled power-tube saturation levels.
- **Settings:**
  ```text
  Paonoff = ON
  Mvposition = POST-PI
  Master = 4.2
  Mvcap = 1 pF
  Mvtrim = 1.25
  Piexcursion = 125 %
  PI Ratio = 0.65
  Beta = 3.0
  NFB Compensation = ON
  Presence = 5.0
  Speaker Impedance Curve = 4x12 Basketweave
  ```
- **Why It Works:** Moving `Mvposition` to `POST-PI` lets the phase inverter overdrive richly even at `Master = 4.2`, while `Mvcap = 1 pF` defeats the bright cap so low-Master settings stay warm rather than fizzy; note that `Presence` and `Depth` naturally soften in `POST-PI` as `Master` is turned down.

### Recipe 6: Auto-Matched Dyna-Cab "Amp-in-the-Room" FRFR Feel (Low-Volume Monitoring)
- **Target Sound:** Restores physical 4x12 air movement, palm-mute "chunk," and warm speaker compression when playing quietly on FRFR wedges, studio monitors, or IEMs.
- **Settings:**
  ```text
  Paonoff = ON
  Auto Spkr Z = ON
  Cabresonance = 110 %
  Speaker Thump = 3.8
  Motordrive = 2.8
  Mdtime = 1200 ms
  Spkrdynamics = 60 %
  Speaker Drive = 1.2
  Spkrbreakup = SOFT
  NFB Compensation = ON
  ```
- **Why It Works:** `Auto Spkr Z = ON` locks the Amp block's electrical impedance curve directly to your active Dyna-Cab, while moderate `Speaker Thump` (`3.8`), thermal `Motordrive` (`Speaker Compression`), and `SOFT` `Speaker Drive` re-introduce the mechanical chest-kick and voice-coil squish your ears expect from a loud guitar stack.

### Recipe 7: FM9 into External Tube Power Amp & Real Guitar Cabinet (4CM / FX Return)
- **Target Sound:** Pure FM9 tube preamp feeding a real physical tube power amp (e.g., Fryette Power Station, Mesa 2:90, or real head FX return) and real guitar cab without stacked power-amp modeling.
- **Settings:**
  ```text
  Paonoff = OFF
  Master = 5.0
  Auto Spkr Z = OFF
  Speaker Impedance Curve = Resistive Load
  Cabresonance = 0 %
  Motordrive = 0.0
  Speaker Drive = 0.0
  Speaker Thump = 0.0
  Spkrdynamics = 0 %
  ```
  *(Also bypass the `Cab` block in the signal chain; use Amp `Level` and `Master` cleanly for unity gain into the external power amp.)*
- **Why It Works:** Setting `Paonoff = OFF` cleanly defeats all virtual power-tube, NFB, transformer, and speaker-load processing (decoupled from `Supply Sag` in modern firmware), preventing muddy double power-amp compression and EQ buildup when the physical tube power section and real cabinet handle those dynamics natively.

### Recipe 8: FM9 into Flat Solid-State Power Amp + Real Guitar Cabinet
- **Target Sound:** Authentic tube power-amp feel and sag from the FM9 feeding a neutral solid-state amp (e.g., Matrix GT1000FX, Seymour Duncan PowerStage) into a physical 4x12 or 2x12 cab.
- **Settings:**
  ```text
  Paonoff = ON
  Auto Spkr Z = OFF
  Speaker Impedance Curve = 4x12 Brit Greenback
  Cabresonance = 70 %
  Motordrive = 0.0
  Speaker Drive = 0.0
  Speaker Thump = 0.0
  Spkrdynamics = 0 %
  NFB Compensation = ON
  ```
  *(Also bypass the `Cab` block; match `Speaker Impedance Curve` to your physical cab or choose `Resistive Load` if bass resonates too strongly.)*
- **Why It Works:** Because a flat solid-state power amp has a high damping factor and adds no tube sag, keeping `Paonoff = ON` restores vital tube-amp/speaker impedance interaction (trimmed to `Cabresonance = 70 %` to avoid boomy doubling), while zeroing `Motordrive`, `Speaker Drive`, `Speaker Thump`, and `Spkrdynamics` lets the physical guitar speakers supply real cone breakup and voice-coil thermal compression naturally.

---

## 6. Source Discrepancies (2023 Blocks Guide & Legacy Docs vs. FW 13.00 Hardware Truth)

1. **`DISTORT_PAONOFF` (`Paonoff`) vs. Legacy `Supply Sag = 0`:** Older documentation (pre-Axe-Fx III FW 16.02 / legacy AX8 & Axe-Fx II guides) stated that turning `Supply Sag` fully counterclockwise (`0.0`) disabled Power Amp Modeling (`p.a. off`). In FM9 FW 13.00, Power Amp Modeling is explicitly controlled by `DISTORT_PAONOFF` (`OFF`/`ON`), and `Supply Sag = 0` simply yields a stiff, non-sagging power supply.
2. **`DISTORT_NFBCOMP` (`NFB Compensation`):** Added after the 2023 Blocks Guide baseline (originating in Axe-Fx III FW 23.03 / FM9 FW 6.x+ and carried into FW 13.00 Cygnus X-4); defaults to `ON` to normalize Amp block output volume across `Beta` (Negative Feedback) changes without coloring tone.
3. **`DISTORT_GLOBALMASTER` (`Globalmaster`):** Introduced in modern firmware (Axe-Fx III FW 24.00 / FM9 FW 6.x+ through 13.00) to support dual-master amplifier architectures (`JS410`, `TX Star`) where `DISTORT_MASTER` acts as Channel Master and `DISTORT_GLOBALMASTER` models the chassis Global Master and its Presence interaction.
4. **Expanded Speaker Impedance Curves & `DISTORT_AUTO_SPKR_Z`:** The 2023 Blocks Guide referenced an earlier subset of speaker impedance curves; FM9 FW 13.00 ships **`112`** curves (`DISTORT_SPKRMODEL`) alongside **`Auto Spkr Z`** (`Auto Dyna-Cab Impedance`) matching FW 13.00's expanded Dyna-Cab library.
5. **Internal Catalog Symbols vs. FM9-Edit Display Labels:** Several mined FW 13.00 symbols retain historic internal names while displaying updated UI names in FM9-Edit: `DISTORT_BETA` = *Negative Feedback*, `DISTORT_MOTORDRIVE` = *Speaker Compression* (formerly *Motor Drive*), `DISTORT_MDTIME` = *Speaker Time Constant*, `DISTORT_SPKRDYNAMICS` = *Speaker Compliance*, `DISTORT_SPKRDCR` = *Speaker Impedance (DCR)*, `DISTORT_DYNIMP` = *Dynamic Damping*, `DISTORT_PAOFFSET` = *Power Tube Mismatch*, `DISTORT_TIMECONST` = *B+ Time Constant*, `DISTORT_XFHPF` / `DISTORT_XFLPF` = *Transformer LF* / *Transformer HF*, `DISTORT_XFMATCH` = *Transformer Match*, `DISTORT_XDRIVE` = *Transformer Drive*, and `DISTORT_AUTO_SPKR_Z` = *Auto Dyna-Cab Impedance*.
6. **Hidden Dynamic Presence / Dynamic Depth on FM9:** In the FW 13.00 catalog, `DISTORT_DYNPRES` (pid 90) and `DISTORT_DYNDEPTH` (pid 91) are flagged `hidden=True` and excluded from controllable FM9 parameters, whereas `DISTORT_DYNIMP` (pid 101, *Dynamic Damping*) is active and exposed.

---

## 7. Sources

- **Tier 1 — Fractal Audio Official Wiki & Documentation:**
  - Fractal Audio Wiki — Amp Block (Power Amp, Power Supply, Speaker & Advanced Pages): https://wiki.fractalaudio.com/wiki/index.php?title=Amp_block
  - Fractal Audio Wiki — Amplifier Models List: https://wiki.fractalaudio.com/wiki/index.php?title=Amplifier_models_list
  - Fractal Audio Wiki — Speaker Impedance Curves & Power Amp Interaction: https://wiki.fractalaudio.com/wiki/index.php?title=Amp_block#Speaker_Impedance_Curve_.28SIC.29
  - Fractal Audio Systems — *Fractal Audio Blocks Guide* (Amp Block Chapter, FM9 / Axe-Fx III / FM3): https://www.fractalaudio.com/downloads/manuals/shared/Fractal-Audio-Blocks-Guide.pdf
  - Fractal Audio Systems — *FM9 Owner's Manual* & Firmware 13.00 Release Notes: https://www.fractalaudio.com/fm9-downloads/
  - Yek's Guide to the Fractal Audio Amp Models: https://wiki.fractalaudio.com/wiki/index.php?title=Yek%27s_Guide_to_the_Fractal_Audio_Amp_Models
- **Tier 2 — Fractal Audio Forum & Cliff Chase Tech Notes:**
  - Fractal Audio Systems Forum — Cliff Chase *Tech Notes* (Speaker Impedance, Negative Feedback, Master Volume, Power Supply Sag, Transformer Matching): https://forum.fractalaudio.com/forums/tech-notes.77/
  - Fractal Audio Systems Forum — Axe-Fx III & FM9 Firmware Release Notes Threads (FW 16.01–16.02 Power Amp decoupling & Transformer LF, Ares 2.00 Speaker Compliance, FW 20.01/21.02 Speaker Thump, FW 22.00 Auto Dyna-Cab Impedance, FW 23.03 NFB Compensation, FW 24.00 Global Master, FM9 FW 13.00 Cygnus X-4): https://forum.fractalaudio.com/forums/fm9-discussion.132/
- **Tier 3 — Tube Amplifier Circuit Engineering References:**
  - Aiken Amplification — Technical Info (Fixed vs. Cathode Bias, Shared vs. Split Cathode, Push-Pull Output Stages, Negative Feedback): https://www.aikenamps.com/index.php/technical-info
  - The Valve Wizard (Merlin Blencowe) — Phase Inverters (Long-Tailed Pair & Cathodyne) and Output Stages: https://www.valvewizard.co.uk/
