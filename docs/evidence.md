# Evidence behind the numbers

Every threshold, weight and curve in MiWhoop came from somewhere. This document
records where, so that anyone wanting to change one knows what they are arguing
with. If you change a constant, change its entry here too.

Last reviewed: 2026-12-24.

**This is not medical advice.** It is a record of the reasoning behind a hobby
app's defaults, written for contributors, not for clinicians or patients.

## How to read this

Each entry states the finding, the source, what MiWhoop does with it, and how
much confidence that deserves:

- **Established** — multiple studies or a recent meta-analysis agree.
- **Reasonable** — supported, but the evidence is thinner or indirect.
- **Our choice** — a design decision that evidence constrains but does not
  determine. These are the ones most worth challenging.

A standing rule for this project: *where we cannot measure something, we say so
rather than estimating it quietly.* Several entries below exist only to record
something we deliberately do **not** claim.

---

## 1. Training volume

**Finding.** The relationship between weekly set volume and hypertrophy is a
square-root curve: diminishing returns, but **no clear plateau**. The minimum
effective dose is around 4 weekly sets per muscle. At an average of ~12 weekly
*fractional* sets, each additional set is associated with roughly 0.24% more
hypertrophy, and growth continues to increase up to around 43 weekly sets.

Critically, the authors report that distinguishing **direct from indirect sets**
("fractional" counting) is essential to predicting adaptation.

**Source.** Pelland et al., *The Resistance Training Dose Response:
Meta-Regressions Exploring the Effects of Weekly Volume and Frequency on Muscle
Hypertrophy and Strength Gains*, Sports Medicine (2025).
<https://pubmed.ncbi.nlm.nih.gov/41343037/>

> Note: this paper is paywalled. The figures above are taken from the abstract
> and secondary summaries, not from a reading of the full methods. Anyone with
> access should verify them and amend this section.

**What MiWhoop does.** Weekly hard sets per muscle group, shown against a
target band derived from the user's goal and per-muscle emphasis.

**Open problem.** The current design shows a fixed 10–20 set band and flags
anything above it. That is wrong twice over: there is no plateau at 20, and sets
are counted whole rather than fractionally. See *Open items* below.

**Confidence.** Established for the shape of the curve. **Our choice** for where
to place per-goal targets inside it.

## 2. Proximity to failure

**Finding.** Hypertrophy increases continuously as a set is terminated closer to
failure, across roughly 0–5 reps in reserve. Strength gain is far less sensitive
to proximity to failure — stopping 3–5 reps short appears to cost little, while
avoiding the fatigue cost of training to failure.

**Source.** Robinson et al., *Exploring the Dose–Response Relationship Between
Estimated Resistance Training Proximity to Failure, Strength Gain, and Muscle
Hypertrophy: A Series of Meta-Regressions*, Sports Medicine 54 (2024).
<https://link.springer.com/article/10.1007/s40279-024-02069-2>

**What MiWhoop does.** Nothing yet — and this is the most consequential gap in
the app. Without a reps-in-reserve figure per set, the phrase "hard set" has no
definition, and every volume number downstream is approximate. Logging RIR is
the highest-value addition to the training log.

**Confidence.** Established.

## 3. Training frequency and the synthesis window

**Finding.** Muscle protein synthesis is elevated for roughly 24–48 hours after
a resistance session in trained lifters, peaking near 24 hours and approaching
baseline by around 36 hours. In untrained beginners the window is longer, up to
about 72 hours. This is the mechanistic argument for training a muscle 2–3 times
per week rather than once.

**Source.** The classic time-course work is MacDougall et al. (1995); the
practical synthesis is widely reproduced. See
<https://www.researchgate.net/publication/14636206_The_Time_Course_for_Elevated_Muscle_Protein_Synthesis_Following_Heavy_Resistance_Exercise>

**What MiWhoop does.** Per-muscle readiness is shown as hours since that muscle
was last trained. The thresholds should be anchored to this window — fresh once
synthesis has returned toward baseline (~36–48 h trained), with a longer window
for users who set their training age to beginner.

**Confidence.** Established for the time course. **Reasonable** for the leap
from "synthesis has returned to baseline" to "this muscle is ready".

## 4. Recovery is not one thing

**Finding.** Following intense resistance training, vagally-mediated HRV is
suppressed for 12–48 hours but is typically **back to baseline by 24 hours**,
while perceptual and neuromuscular markers remain suppressed at 48 hours. The
markers correlate weakly with each other, and the relationships were inconsistent
across time.

**Source.** *Heart Rate Variability, Neuromuscular and Perceptual Recovery
Following Resistance Training*, Sports 2019;7(10):225.
<https://pmc.ncbi.nlm.nih.gov/articles/PMC6835520/>

**What this means for us.** MiWhoop's recovery score is built from HRV proxy,
resting heart rate and sleep — all **systemic and autonomic**. It will therefore
report "recovered" while a muscle group trained two days ago is still impaired.
For an endurance tracker that is acceptable. For a lifting app it is the single
largest blind spot in the design.

The intended answer is to keep two separate figures and never merge them:

- **Systemic readiness** — from the band. Answers "how hard can I go today".
- **Local readiness** — per muscle, from training volume, time since the
  session, and a brief subjective input. Answers "can I train *this* today".

**Confidence.** Established that the markers diverge. **Our choice** for how to
model local fatigue, which is not something the band can measure at all.

## 5. What we do not claim about HRV

**Finding.** HRV-guided training has reasonable support in **endurance** work,
where it appears to improve consistency of adaptation and autonomic outcomes.
Direct randomised comparisons of HRV-guided versus fixed **resistance** training
are rare, small, and usually mix hypertrophy with conditioning.

**Sources.**
<https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7663087/> and
<https://pmc.ncbi.nlm.nih.gov/articles/PMC10828341/>

**What MiWhoop does.** It does **not** tell the user that gating their lifting
on a recovery score is evidence-based, because for lifting it is not.

Instead, the insight layer reports associations found *in the user's own data* —
for example, whether they hit their rep targets more often on high-recovery days
— with the sample size attached and in correlational language. That is an
observation about one person, which is a claim we can actually support.

A second limitation compounds this: these bands expose no RR intervals, so our
"HRV index" is itself a proxy derived from the band's stress score. See the
README.

**Confidence.** Established that the resistance-training evidence is thin. This
entry exists to stop a future contributor from writing marketing copy the
evidence does not support.

## 6. Sleep

**Finding.** A single night of total sleep deprivation reduced postprandial
muscle protein synthesis by about 18%, raised cortisol by about 21% and lowered
testosterone by about 24% — but had **little effect on acute muscle strength**.

**Source.** Lamon et al., *The effect of acute sleep deprivation on skeletal
muscle protein synthesis and the hormonal environment*, Physiological Reports
(2021). <https://pmc.ncbi.nlm.nih.gov/articles/PMC7785053/>

**What MiWhoop should do.** After a bad night, do **not** advise skipping the
session. The accurate message is that today's performance is largely intact
while adaptation is impaired — so train, prioritise protein, and protect tonight's
sleep. Most apps get this backwards and tell the user to rest.

**Confidence.** Established for acute deprivation. **Reasonable** when
extrapolated to a merely poor night rather than a fully sleepless one.

## 7. Protein

**Finding.** Protein intake benefits hypertrophy up to roughly 1.6 g/kg/day,
with the confidence interval extending to about 2.2 g/kg. Distribution matters
as well as the total: roughly 0.3–0.5 g/kg per meal across 3–5 meals, with
approximately 2.5–3 g of leucine per meal.

**Source.** Morton et al., *A systematic review, meta-analysis and
meta-regression of the effect of protein supplementation on resistance
training-induced gains in muscle mass and strength in healthy adults*, BJSM
(2018). <https://pubmed.ncbi.nlm.nih.gov/28698222/>

**What MiWhoop does.** A daily protein target of 1.8 g/kg sits inside the
supported range. The Fuel screen currently tracks only the daily total.

**Open problem.** Distribution is not tracked, so the app cannot distinguish
165 g eaten across four meals from the same amount in two.

**Confidence.** Established.

## 8. Deloads

**Finding.** Deloading on a fixed calendar is weakly supported. A 2024 trial
found that a week of complete training cessation mid-programme produced *worse*
strength gains than training through, with no hypertrophy advantage. Backing off
in response to persistent fatigue signals is better supported than scheduling,
particularly at genuinely high volumes (~15+ sets per muscle per week).

**What MiWhoop should do.** Suggest a **reduced-volume** week — not rest — when
two or more fatigue signals persist across sessions. The inputs already exist:
rep-target miss rate, stalled estimated 1RM, elevated resting heart rate, and a
falling HRV index. No new data collection is required.

**Confidence.** Reasonable. The deload literature is noisier than the volume
literature, and much of current practice is convention rather than evidence.

## 9. Realistic rate of gain

**Finding.** Natural lean mass gain is roughly 1–1.5% of bodyweight per month
for beginners under good conditions, 0.5–1% for intermediates, and less for
advanced lifters.

**What MiWhoop does.** The lean-bulk phase targets a rate of weight gain and
reports whether the user is on pace over a 4-week window rather than
week to week.

**Open problem.** The target rate is currently fixed. It should be derived from
the training-age field that setup already collects, since the default is too
aggressive for an advanced lifter and would mostly add fat.

**Confidence.** Reasonable. These figures are widely cited coaching heuristics
rather than the output of a single strong trial.

---

## Constants that are ours, not the literature's

Recorded separately so nobody mistakes them for findings.

| Constant | Where | Basis |
|---|---|---|
| Strain curve knee 35, ceiling 500 | `metrics/Strain.kt` | Our calibration so a typical day lands near 7–11 and a very hard day near 18. Not from any paper. |
| Recovery weights 0.50 / 0.25 / 0.25 | `metrics/Recovery.kt` | Mirrors the emphasis commercial trackers place on HRV. Not independently validated. |
| `tanh(z / 1.5)` scoring curve | `metrics/Recovery.kt` | Chosen to be smooth and bounded so one unusual night moves the score without pinning it. |
| 14-day EWMA baseline | `metrics/Physiology.kt` | A judgement about how fast a physiological baseline should move. |
| 30-minute rolling minimum for RHR | `metrics/Physiology.kt` | Convention among recovery trackers; avoids a single low beat defining the figure. |
| Sleep need = baseline + damped debt + strain allowance | `metrics/Sleep.kt` | Structure follows commercial trackers; the damping factor and caps are ours. |
| REM > 55, deep > 42 stage thresholds | `metrics/Sleep.kt` | The band's own scoring, as decoded by Gadgetbridge. Not independent staging. |
| Max HR = 211 − 0.64 × age | `metrics/Physiology.kt` | Nes et al. (2013). More accurate across adults than 220 − age. |
| Banister TRIMP coefficients | `metrics/Physiology.kt` | Published sex-specific constants; `UNSPECIFIED` averages them rather than assuming male. |

## Open items

Where the code and this document currently disagree. Each is a good first issue.

1. **Fractional set counting** — count indirect work at a fraction of a set
   (§1). Needs an exercise library with primary and secondary muscle mappings.
2. **Log reps in reserve per set** (§2). Prerequisite for defining a hard set.
3. **Replace the fixed 10–20 target band** with a minimum-effective marker and a
   diminishing-returns curve (§1).
4. **Split local from systemic readiness** (§4). The largest architectural gap.
5. **Anchor per-muscle readiness to the synthesis window**, longer for beginners
   (§3).
6. **Track per-meal protein distribution**, not only the daily total (§7).
7. **Fatigue-triggered deload suggestion** rather than a calendar (§8).
8. **Derive the lean-bulk rate from training age** (§9).
