#!/usr/bin/env node
/*
 * Static CSS lint for keyboard.css (zero deps, plain node).
 *
 * Two device incidents from batches 4/5 were CSS-layer defects that the mock
 * bridge (no CSS engine) could never see:
 * `.tool { display:flex }` beat the UA `[hidden]` rule, so
 *            compose controls were always visible;
 * `touch-action: none` on children of an `overflow-x: auto`
 *            strip killed its horizontal drag.
 * This lint encodes both failure shapes so they surface locally instead of
 * on the device. Run: node scripts/verify/css_lint.js (wired into run-all).
 */
'use strict';

const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const CSS = fs.readFileSync(
    path.join(ROOT, 'app/src/main/assets/keyboard/keyboard.css'), 'utf8');
const HTML = fs.readFileSync(
    path.join(ROOT, 'app/src/main/assets/keyboard/index.html'), 'utf8');
const JS = fs.readFileSync(
    path.join(ROOT, 'app/src/main/assets/keyboard/keyboard.js'), 'utf8');

let failures = 0;
const ruleFails = {};
function fail(rule, message) {
    ruleFails[rule] = (ruleFails[rule] || 0) + 1;
    failures += 1;
    console.log(`FAIL ${rule}: ${message}`);
}
function pass(rule, message) {
    if (!ruleFails[rule]) console.log(`PASS ${rule}: ${message}`);
}

// ---- parse rule blocks: selector { declarations }
const blocks = [];
const blockRe = /([^{}]+)\{([^{}]*)\}/g;
let match;
while ((match = blockRe.exec(CSS))) {
    blocks.push({
        selector: match[1].trim().replace(/\s+/g, ' '),
        body: match[2],
    });
}

// ---- R1: touch-action:none must stay off scroll-container children.
// `none` is only sanctioned on the letter-key grid (keys preventDefault
// touchstart by design and never live in a horizontal scroller). Anything
// else needs an explicit, commented addition to this list.
// ink-canvas: 手写书写区（issue #28）——非滚动容器，笔迹事件全
// preventDefault，touch-action:none 封掉浏览器默认手势。
// calc-key: calculator keys own local cursor/delete gestures and never scroll.
// voice-dock: #141 fixed floating controls own drag and slide-to-cancel, outside all scrollers.
const ALLOW_TOUCH_NONE = new Set(['calc-key', 'kb-key', 'pair-drag', 'height-handle', 'hc-track', 'ink-canvas', 'float-grip', 'float-resize', 'voice-dock']); // height-handle/hc-track: keyboard-height drag surfaces (the height handle, the band-floating card) - fixed inside their own card, never inside an overflow-x scroller; pair-drag: settings drag handle, never inside an overflow-x scroller; ink-canvas: handwriting pad (issue #28), never inside a scroller; float-grip/float-resize: #55 floating keyboard drag/resize handles, absolutely positioned in the IME canvas, never inside a scroller
for (const block of blocks) {
    if (!/touch-action:\s*none/.test(block.body)) continue;
    const classes = [...block.selector.matchAll(/\.([a-zA-Z][\w-]*)/g)]
        .map(m => m[1]);
    const ok = classes.some(c => ALLOW_TOUCH_NONE.has(c));
    if (!ok) {
        fail('R1 touch-action',
            `${block.selector} uses touch-action:none - if it renders inside ` +
            'an overflow-x container this kills the drag; use pan-x or add ' +
            'the class to ALLOW_TOUCH_NONE with a reason');
    }
}
pass('R1 touch-action', 'no touch-action:none outside the key grid');

// ---- R2: elements toggled via [hidden] must keep a [hidden] display rule.
// Any author `display:` declaration on the base selector beats the UA
// `[hidden] { display:none }`, which is exactly the Bug shape.
const hiddenIds = new Set();
for (const m of HTML.matchAll(/id="([\w-]+)"[^>]*\shidden(?:\s|>)/g)) {
    hiddenIds.add(m[1]);
}
for (const m of JS.matchAll(/getElementById\('([\w-]+)'\)\.hidden\s*=/g)) {
    hiddenIds.add(m[1]);
}
let checked = 0;
for (const id of hiddenIds) {
    const baseRe = new RegExp(`(^|[\\s,])#${id}(\\[[^\\]]*\\])?\\s*([,{]|$)`);
    const hiddenRe = new RegExp(`(^|[\\s,])#${id}\\[hidden\\]([\\s,{]|$)`);
    let hasDisplay = false;
    let hasHiddenNone = false;
    for (const block of blocks) {
        if (!baseRe.test(block.selector)) continue;
        if (/display:\s*[a-z-]+/.test(block.body)) hasDisplay = true;
        if (hiddenRe.test(block.selector) &&
            /display:\s*none/.test(block.body)) hasHiddenNone = true;
    }
    if (hasDisplay && !hasHiddenNone) {
        fail('R2 hidden', `#${id} has an author display declaration but no ` +
            '`#id[hidden] { display: none }` to keep the hidden state working');
    }
    if (hasDisplay) checked += 1;
}
pass('R2 hidden', `display-bearing hidden targets checked (${checked} with ` +
    `display rules of ${hiddenIds.size} hidden ids)`);

// ---- R3: scroll containers declared in the harness must exist in CSS.
// mock_bridge_harness.js hard-codes OVERFLOW_X_IDS to model scrollability;
// a rename in CSS would silently un-drag every strip while mock stays green.
const harness = fs.readFileSync(
    path.join(ROOT, 'scripts/verify/mock_bridge_harness.js'), 'utf8');
const declared = [...harness.matchAll(/OVERFLOW_X_IDS\s*=\s*\[([^\]]*)\]/g)]
    .flatMap(m => [...m[1].matchAll(/'([\w-]+)'/g)].map(x => x[1]));
for (const id of declared) {
    if (!new RegExp(`#${id}\\s*\\{[^}]*overflow-x:\\s*(auto|scroll)`).test(CSS)) {
        fail('R3 overflow', `harness models #${id} as overflow-x:auto but ` +
            'keyboard.css has no such rule; sync OVERFLOW_X_IDS with CSS');
    }
}
pass('R3 overflow', `all ${declared.length} harness scroll containers exist in CSS`);

// ---- R4: cursor tools layout — Shift pinned left, arrows pushed right.
// The DOM order stays shift,left,up,down,right; the left arrow's auto margin
// consumes the free space so the arrow cluster hugs the right edge.
const cursorRightRule = /#candidates\.cursor-bar\s+\.cursor-tool\[data-cursor-key="left"\]\s*\{[^}]*margin-left:\s*auto/.test(CSS);
if (!cursorRightRule) {
    fail('R4 cursor layout',
        'missing `#candidates.cursor-bar .cursor-tool[data-cursor-key="left"] ' +
        '{ margin-left: auto }` — Shift must stay left, arrows right');
}
pass('R4 cursor layout', 'Shift pinned left, arrow cluster pushed right');

// ---- R5: hidden-letter-area must collapse T9/stroke grids to the bottom row.
// T9/stroke render one .t9-grid container instead of multiple .kb-row
// children, so the generic "#qwertyLayer > :not(:last-child)" rule leaves the
// entire key grid inside a 128dp window: the bottom row (and the long-press
// mode toggle that restores letters) gets clipped off screen, bricking the IME.
const t9Hidden =
    /body\.letters-hidden\s+#qwertyLayer\s+\.t9-grid\s*\{[^}]*display:\s*block/.test(CSS) &&
    /body\.letters-hidden\s+#qwertyLayer\s+\.t9-grid\s*>\s*:not\(\.t9-r4\)\s*\{[^}]*display:\s*none\s*!important/.test(CSS) &&
    /body\.letters-hidden\s+#qwertyLayer\s+\.t9-r4\s*\{[^}]*display:\s*flex/.test(CSS);
if (!t9Hidden) {
    fail('R5 hidden T9',
        'missing body.letters-hidden #qwertyLayer .t9-grid / .t9-r4 rules — ' +
        'T9 bottom row must stay visible inside the compact window');
}
pass('R5 hidden T9', 'T9/stroke hidden-letter-area keeps bottom row only');

// ---- R6: hidden-letter-area collapse must target #qwertyLayer only.
// A broad `body.letters-hidden .kb-layer` also crushes quick settings /
// stats / edit / calculator / numpad views when native grants full height
// (hwPanelHeightState="full"), hiding their close entry and bricking the IME.
const scopedHidden =
    /body\.letters-hidden\s+#qwertyLayer\s*\{[^}]*flex:\s*0\s+0\s+auto/.test(CSS) &&
    /body\.letters-hidden\s+#qwertyLayer\s*>\s*:not\(:last-child\)\s*\{[^}]*display:\s*none\s*!important/.test(CSS) &&
    !/body\.letters-hidden\s+\.kb-layer\b/.test(CSS);
if (!scopedHidden) {
    fail('R6 hidden scope',
        'hidden-letter-area rules must be scoped to #qwertyLayer only — ' +
        'never body.letters-hidden .kb-layer (crushes independent panels)');
}
pass('R6 hidden scope', 'hidden-letter-area collapse targets main key layer only');

// ---- R7: hidden-letter-area must collapse handwriting .ink-layout to the bottom row.
// Handwriting renders one .ink-layout container (~397px tall), not multiple
// .kb-row children or a .t9-grid. Without this rule the compact 128dp window
// clips the bottom row and the long-press mode toggle that restores letters,
// bricking the IME (same failure class as R5 for T9).
const inkHidden =
    /body\.letters-hidden\s+#qwertyLayer\s+\.ink-layout\s*\{[^}]*height:\s*var\(--ink-row-h/.test(CSS) &&
    /body\.letters-hidden\s+#qwertyLayer\s+\.ink-layout\s*>\s*:not\(\.ink-bottom\)\s*\{[^}]*display:\s*none\s*!important/.test(CSS);
if (!inkHidden) {
    fail('R7 hidden handwriting',
        'missing body.letters-hidden #qwertyLayer .ink-layout / .ink-bottom rules — ' +
        'handwriting bottom row must stay visible inside the compact window');
}
pass('R7 hidden handwriting', 'handwriting hidden-letter-area keeps bottom row only');

// ---- R8: cursor-bar Shift width must be driven by --cursor-shift-width.
// Setting → Input → Keyboard feel adjusts the Shift key width (38-160px)
// through hello → CSS variable; the rule must keep the 38px default so old
// APKs / hello snapshots without the field render the original compact bar.
const shiftWidthRule =
    /#candidates\.cursor-bar\s+\.cursor-tool\[data-cursor-key="shift"\]\s*\{[^}]*width:\s*var\(--cursor-shift-width\s*,\s*38px\)/.test(CSS);
if (!shiftWidthRule) {
    fail('R8 cursor shift width',
        'missing `#candidates.cursor-bar .cursor-tool[data-cursor-key="shift"] ' +
        '{ width: var(--cursor-shift-width, 38px) }` — Shift width must be configurable');
}
pass('R8 cursor shift width', 'cursor Shift width driven by --cursor-shift-width (38px default)');

// ---- R9: selection-locked grey-out must leave the backspace key ungreyed.
// Selected-text long-press backspace deletes the selection once; greying it
// out would falsely advertise it as unavailable.
const lockedGrey = CSS.match(/body\.selection-locked\s+\.kb-key[^{]*\{[^}]*filter:\s*grayscale\(1\)/);
if (!lockedGrey || !/body\.selection-locked\s+\.kb-key:not\(\[data-role="backspace"\]\)/.test(lockedGrey[0])) {
    fail('R9 selection backspace',
        'selection-locked grey-out must target .kb-key:not([data-role="backspace"]) — ' +
        'backspace stays lit for long-press delete-selection');
}
pass('R9 selection backspace', 'backspace excluded from selection-locked grey-out');

// ---- R10: selection copy/paste must be an in-flow key row, not a floating overlay.
const selectionActionsRule = CSS.match(/#selectionActions\s*\{[^}]*\}/);
const actionsBarRule = CSS.match(/\.selection-actions-bar\s*\{[^}]*\}/);
const lockedFirstRow = /body\.selection-locked\s+#qwertyLayer\s*>\s*\.kb-row:first-child\s*\{\s*display:\s*none/.test(CSS);
if (!selectionActionsRule || /position:\s*absolute/.test(selectionActionsRule[0]) ||
    !actionsBarRule || /box-shadow|background:\s*var\(--panel\)/.test(actionsBarRule[0]) ||
    !lockedFirstRow) {
    fail('R10 selection actions in key row',
        '#selectionActions must be an in-flow key row (no absolute/overlay card), ' +
        '.selection-actions-bar must have no panel background/shadow, and ' +
        'body.selection-locked #qwertyLayer > .kb-row:first-child must hide the replaced row');
}
pass('R10 selection actions in key row', 'copy/paste shares the key row level');

// ---- R11: backspace and paste long-press ring timer.
if (!/\.holding-ring\s+\.hold-ring-progress\s*\{[^}]*animation:\s*hold-ring-sweep/.test(CSS)) {
    fail('R11 hold ring timer', 'missing .holding-ring .hold-ring-progress animation: hold-ring-sweep');
}
pass('R11 hold ring timer', 'long-press ring animation present');

console.log(failures ? `\ncss_lint: ${failures} failure(s)` : '\ncss_lint: all rules pass');
process.exit(failures ? 1 : 0);
