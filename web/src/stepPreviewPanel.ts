// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { Maneuver } from "./directions.js";
import type { StepPreviewState } from "./stepPreview.js";

/** `auto` follows the system's light or dark setting. */
export type StepPreviewTheme = "light" | "dark" | "auto";

/** The panel's colours, as the apps' route planner Preview. */
export const STEP_PREVIEW_COLORS = {
  primary: "#1C8B67",
  tile: "#0B5D43",
  chip: "#E8F5EF",
  chipText: "#0B5D43",
  chipDark: "#233B33",
  chipTextDark: "#34C08D",
  exit: "#D93025",
  exitDark: "#F28B82",
} as const;

const STYLE_ID = "remaply-step-preview-style";

const CSS = `
.remaply-step-preview{--rsp-surface:#FFFFFF;--rsp-title:#111827;--rsp-subtle:#626A7A;--rsp-muted:#F1F3F6;--rsp-track:#E6EAF0;
--rsp-chip:${STEP_PREVIEW_COLORS.chip};--rsp-chip-text:${STEP_PREVIEW_COLORS.chipText};--rsp-exit:${STEP_PREVIEW_COLORS.exit};
position:absolute;left:50%;bottom:12px;transform:translateX(-50%);z-index:3;box-sizing:border-box;width:calc(100% - 24px);max-width:440px;
padding:12px 16px 16px;border-radius:24px;background:var(--rsp-surface);color:var(--rsp-title);box-shadow:0 -4px 24px rgba(0,0,0,.16);
font:15px/1.35 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;display:flex;flex-direction:column;gap:14px}
.remaply-step-preview[data-theme=dark]{--rsp-surface:#151B1F;--rsp-title:#F3F4F6;--rsp-subtle:#C3CAD1;--rsp-muted:#232B30;--rsp-track:#2C373D;
--rsp-chip:${STEP_PREVIEW_COLORS.chipDark};--rsp-chip-text:${STEP_PREVIEW_COLORS.chipTextDark};--rsp-exit:${STEP_PREVIEW_COLORS.exitDark}}
@media (prefers-color-scheme:dark){.remaply-step-preview[data-theme=auto]{--rsp-surface:#151B1F;--rsp-title:#F3F4F6;--rsp-subtle:#C3CAD1;--rsp-muted:#232B30;
--rsp-track:#2C373D;--rsp-chip:${STEP_PREVIEW_COLORS.chipDark};--rsp-chip-text:${STEP_PREVIEW_COLORS.chipTextDark};--rsp-exit:${STEP_PREVIEW_COLORS.exitDark}}}
.remaply-step-preview *{box-sizing:border-box}
.remaply-step-preview button{font:inherit;cursor:pointer;border:0;-webkit-tap-highlight-color:transparent}
.remaply-step-preview button:focus-visible{outline:3px solid ${STEP_PREVIEW_COLORS.primary};outline-offset:2px}
.remaply-step-preview button:disabled{cursor:default}
.remaply-step-preview .rsp-top{display:flex;align-items:center;justify-content:space-between}
.remaply-step-preview .rsp-chip{display:inline-flex;align-items:center;gap:6px;padding:6px 10px;border-radius:999px;background:var(--rsp-chip);
color:var(--rsp-chip-text);font-size:13px;font-weight:800;letter-spacing:.4px}
.remaply-step-preview .rsp-exit{display:inline-flex;align-items:center;gap:5px;min-height:44px;padding:0 4px;background:none;color:var(--rsp-exit);font-size:14px;font-weight:800}
.remaply-step-preview .rsp-turn{display:flex;align-items:center;gap:14px}
.remaply-step-preview .rsp-tile{flex:none;display:grid;place-items:center;width:56px;height:56px;border-radius:18px;background:${STEP_PREVIEW_COLORS.tile};color:#FFFFFF}
.remaply-step-preview .rsp-instruction{margin:0;font-size:19px;font-weight:800;line-height:1.25}
.remaply-step-preview .rsp-distance{margin:3px 0 0;font-size:14px;color:var(--rsp-subtle)}
.remaply-step-preview .rsp-progress{display:flex;align-items:center;gap:10px}
.remaply-step-preview .rsp-track{flex:1;height:6px;border-radius:999px;background:var(--rsp-track);overflow:hidden}
.remaply-step-preview .rsp-fill{height:100%;border-radius:999px;background:${STEP_PREVIEW_COLORS.primary};transition:width .25s ease}
.remaply-step-preview .rsp-count{font-size:14px;font-weight:800;font-variant-numeric:tabular-nums}
.remaply-step-preview .rsp-buttons{display:flex;gap:10px}
.remaply-step-preview .rsp-back,.remaply-step-preview .rsp-next{flex:1;display:inline-flex;align-items:center;justify-content:center;gap:6px;height:54px;border-radius:16px;font-size:16px;font-weight:700}
.remaply-step-preview .rsp-back{background:var(--rsp-muted);color:var(--rsp-title)}
.remaply-step-preview .rsp-back:disabled{opacity:.6;color:var(--rsp-subtle)}
.remaply-step-preview .rsp-next{background:${STEP_PREVIEW_COLORS.primary};color:#FFFFFF;font-weight:800;font-size:17px}
.remaply-step-preview .rsp-next:disabled{opacity:.4}
@media (prefers-reduced-motion:reduce){.remaply-step-preview .rsp-fill{transition:none}}
`;

const ARROW = "M12 3l6 7h-4v11h-4V10H6z";
/** Rotation of the plain arrow for each turn. */
const ROTATION: Partial<Record<Maneuver, number>> = {
  straight: 0, depart: 0, merge: 0, other: 0,
  slight_right: 35, keep_right: 25, ramp_right: 35, right: 90, sharp_right: 135,
  slight_left: -35, keep_left: -25, ramp_left: -35, left: -90, sharp_left: -135,
};

const svg = (body: string, extra = "", size = 28) =>
  `<svg aria-hidden="true" width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"${extra}>${body}</svg>`;

/** The turn's icon, as SVG markup. Exported for apps drawing their own panel. */
export function maneuverIconSvg(maneuver: Maneuver): string {
  switch (maneuver) {
    case "arrive":
      return svg(`<path fill-rule="evenodd" d="M12 21.5s-7-6.1-7-11.5a7 7 0 0 1 14 0c0 5.4-7 11.5-7 11.5zM12 7.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z"/>`);
    case "uturn":
      return svg(`<path d="M17 21V10a5 5 0 0 0-10 0v4H4l4.5 5 4.5-5h-3v-4a2 2 0 0 1 4 0v11z"/>`);
    case "roundabout":
      return svg(`<path d="M12 6a6 6 0 1 0 6 6h-2.5A3.5 3.5 0 1 1 12 8.5V11l4-3.75L12 3.5z"/><path d="M10.75 17h2.5v5h-2.5z"/>`);
    case "ferry":
      return svg(`<path d="M6 6h12v5l2 1-2.5 6.5c-1.6 0-2.6-.8-3.5-1.5-.9.7-1.9 1.5-3 1.5s-2.1-.8-3-1.5c-.9.7-1.9 1.5-3.5 1.5L2 12l2-1V6zm2 2v2.2L12 8.5l4 1.7V8zM3 20.5c1.7 0 2.9-.7 4-1.5 1.1.8 2.3 1.5 5 1.5s3.9-.7 5-1.5c1.1.8 2.3 1.5 4 1.5V22c-1.7 0-2.9-.6-4-1.3-1.1.7-2.3 1.3-5 1.3s-3.9-.6-5-1.3C5.9 21.4 4.7 22 3 22z"/>`);
    default:
      return svg(`<path d="${ARROW}"/>`, ` style="transform:rotate(${ROTATION[maneuver] ?? 0}deg)"`);
  }
}

const EYE = svg(`<path d="M12 5c5 0 9 4.5 10 7-1 2.5-5 7-10 7S3 14.5 2 12c1-2.5 5-7 10-7zm0 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8zm0 2a2 2 0 1 1 0 4 2 2 0 0 1 0-4z"/>`, "", 15);
const CLOSE = svg(`<path d="M6.4 5 12 10.6 17.6 5 19 6.4 13.4 12l5.6 5.6-1.4 1.4-5.6-5.6L6.4 19 5 17.6 10.6 12 5 6.4z"/>`, "", 14);
const LEFT = svg(`<path d="M15.4 5.4 14 4l-8 8 8 8 1.4-1.4L8.8 12z"/>`, "", 16);
const RIGHT = svg(`<path d="M8.6 5.4 10 4l8 8-8 8-1.4-1.4 6.6-6.6z"/>`, "", 16);

function element<K extends keyof HTMLElementTagNameMap>(tag: K, className: string, html = ""): HTMLElementTagNameMap[K] {
  const el = document.createElement(tag);
  el.className = className;
  if (html) el.innerHTML = html;
  return el;
}

/** The built-in panel `StepPreview` shows at the bottom of the map. */
export class StepPreviewPanel {
  private readonly root: HTMLElement;
  private readonly tile: HTMLElement;
  private readonly instruction: HTMLElement;
  private readonly distance: HTMLElement;
  private readonly fill: HTMLElement;
  private readonly count: HTMLElement;
  private readonly back: HTMLButtonElement;
  private readonly next: HTMLButtonElement;
  private readonly nextLabel: HTMLElement;

  constructor(
    container: HTMLElement,
    handlers: { theme: StepPreviewTheme; onBack: () => void; onNext: () => void; onExit: () => void },
  ) {
    if (!document.getElementById(STYLE_ID)) {
      const style = document.createElement("style");
      style.id = STYLE_ID;
      style.textContent = CSS;
      document.head.appendChild(style);
    }
    this.root = element("section", "remaply-step-preview");
    this.root.dataset.theme = handlers.theme;
    this.root.setAttribute("aria-label", "Route preview");

    const top = element("div", "rsp-top");
    top.append(element("span", "rsp-chip", `${EYE}PREVIEW`));
    const exit = element("button", "rsp-exit", `${CLOSE}Exit preview`);
    exit.type = "button";
    exit.addEventListener("click", handlers.onExit);
    top.append(exit);

    const turn = element("div", "rsp-turn");
    this.tile = element("div", "rsp-tile");
    const text = element("div", "");
    this.instruction = element("p", "rsp-instruction");
    this.instruction.setAttribute("aria-live", "polite");
    this.distance = element("p", "rsp-distance");
    text.append(this.instruction, this.distance);
    turn.append(this.tile, text);

    const progress = element("div", "rsp-progress");
    const track = element("div", "rsp-track");
    this.fill = element("div", "rsp-fill");
    track.append(this.fill);
    this.count = element("span", "rsp-count");
    progress.append(track, this.count);

    const buttons = element("div", "rsp-buttons");
    this.back = element("button", "rsp-back", `${LEFT}<span>Back</span>`);
    this.back.type = "button";
    this.back.setAttribute("aria-label", "Previous step");
    this.back.addEventListener("click", handlers.onBack);
    this.next = element("button", "rsp-next");
    this.next.type = "button";
    this.nextLabel = element("span", "");
    this.next.append(this.nextLabel);
    this.next.insertAdjacentHTML("beforeend", RIGHT);
    this.next.addEventListener("click", handlers.onNext);
    buttons.append(this.back, this.next);

    this.root.append(top, turn, progress, buttons);
    container.append(this.root);
  }

  /** Show [state]'s step. */
  show(state: StepPreviewState): void {
    const { step, index, count, isFirst, isLast } = state;
    this.tile.innerHTML = maneuverIconSvg(step.maneuver);
    this.instruction.textContent = step.instruction;
    this.distance.textContent = step.distance ? `for ${step.distance}` : "";
    this.distance.hidden = !step.distance;
    this.fill.style.width = `${(count > 0 ? (index + 1) / count : 0) * 100}%`;
    this.count.textContent = `${index + 1} / ${count}`;
    this.count.setAttribute("aria-label", `Step ${index + 1} of ${count}`);
    this.back.disabled = isFirst;
    this.next.disabled = isLast;
    this.nextLabel.textContent = isLast ? "Arrived" : "Next";
    this.next.setAttribute("aria-label", isLast ? "Arrived" : "Next step");
  }

  /** The panel's height in pixels, to keep the camera's target clear of it. */
  height(): number {
    return this.root.offsetHeight || 230;
  }

  remove(): void {
    this.root.remove();
  }
}
