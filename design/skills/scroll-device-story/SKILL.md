---
name: scroll-device-story
description: Build a scroll-driven product landing page where ONE 3D device (an Android phone running the app) flies through every section and acts out each feature, inspired by the Kilnhouse "one can, one scroll, one story" playbook but much lighter (no WebGL, no build step). Use when asked for a scroll-story / scrollytelling page, a 3D phone mock-up that animates with scroll, or "the Kilnhouse flow" for Aagu AI or another app.
---

# Scroll device story

One device, one scroll, one story. The phone on the first screen is the same phone that
shows each feature and lands in the final call to action. Nothing jumps between scenes.

Idea credit: the public playbook github.com/alagappan567/kilnhouse-tin-can-playbook
(Kilnhouse, a three.js can site). This skill keeps its architecture and drops its weight.
Reference build: `design/landing/index.html` in this repo.

## Keep from Kilnhouse

1. **One actor.** A single fixed device element sits between back panels (giant type) and
   front panels (copy). Every section moves the same element.
2. **One rig.** A plain object holds the device pose (x, y as fractions of the viewport,
   scale, rotateX/Y/Z) plus 0..1 progress per stage. Only the director writes it; only the
   render loop reads it.
3. **One director.** Measure each section's top and pinned length on load and resize
   (debounced ~180 ms). Per frame: local progress = clamp01((scrollY - top) / pin).
   Each stage has a pose; the target pose eases between neighbouring stage poses.
4. **Damped render loop.** `current += (target - current) * (1 - exp(-7 * dt))`.
   Smooth for free, exact mapping, reversible on scroll-up.
5. **Stages are tall sections** (200-280vh) with a viewport-tall `position: sticky` panel.
6. **Velocity lean.** Smoothed scroll velocity tilts the device slightly (clamp ±0.35 rad)
   and skews giant back type a few degrees.
7. **Pointer parallax** in the hero only, faded out as the story starts.
8. **Performance:** never read layout inside a frame (cache `innerHeight` and section
   tops); animate only `transform` and `opacity`; set CSS variables on the smallest
   subtree; stop the loop when settled.
9. **Phones get less, not worse:** smaller device placed under the copy, same story.

## Drop

three.js, shaders, GLTF models, Lenis, GSAP, preloader games, particle storms, shop
builders. Use CSS 3D (`perspective`, `transform-style: preserve-3d`) with layered divs for
body, edge and screen. Plain HTML/CSS/JS in one file, no build.

## The device

- Body: rounded rect, ~9:19.5, dark frame, 3-4 stacked edge layers in Z for thickness,
  punch-hole camera. No fake status icons that pretend to be real.
- Screen: real HTML, so each stage swaps app UI (message, share sheet, scan line, risk
  meter, reasons, next step). Use the brand system.
- Sheen: gradient overlay whose position follows rotateY so it reads as glass.
- Shadow: blurred ellipse below, scaled with the device's lift.

## Stage recipe (rename for the product)

| Stage | Device does | Panel says |
|---|---|---|
| Hero | floats, follows pointer, idle bob | promise + CTA |
| Receive | turns to face you, example message slides in | the problem |
| Share | share sheet rises, app is tapped | how to start |
| Check | scan line reads the message, risky words light up | on-device check |
| Answer | risk meter fills, reasons tick in | the result |
| Private | phone pulls back, a ring closes round it | trust |
| Land | phone settles beside the CTA | join / download |

## Honesty rules

- Label every sample message "Example". Never present one as a real person's.
- No invented user counts, ratings, accuracy figures, partners or testimonials.
- Only claim features the app has; leave a visible [PLACEHOLDER] for missing facts.
- Text in a language you can't verify goes to a native speaker: placeholder, not a guess.

## Accessibility

- `prefers-reduced-motion: reduce` → no scrubbing or lean; device shows each stage's final
  state, sections scroll normally.
- All content is real DOM text in reading order; the device is `aria-hidden` when it only
  mirrors text that the panels also state.
- Body contrast ≥ 4.5:1. Buttons are `<a>`/`<button>`, ≥ 44 px.

## Check before handing over

Open in a browser at 1440×900 and 390×844. Scroll down and back up: the device must never
jump, cover copy, or leave the viewport mid-stage. Console has no errors.
