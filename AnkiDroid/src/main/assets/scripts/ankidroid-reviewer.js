"use strict";
globalThis.ankidroid = globalThis.ankidroid || {};

/** Hold card rendering until the renderer has applied the native zoom reset. */
globalThis.ankidroid.waitForZoomReset = function (scale) {
    _queueAction(
        () =>
            new Promise(resolve => {
                const viewport = window.visualViewport;
                function onResize() {
                    if (Math.abs(viewport.scale - scale) >= 0.001) return;
                    viewport.removeEventListener("resize", onResize);
                    resolve();
                }
                viewport.addEventListener("resize", onResize);
                // The reset may have completed before this queued action runs.
                onResize();
            }),
    );
};

globalThis.ankidroid.userAction = function (number) {
    try {
        let userJs = globalThis[`userJs${number}`];
        if (userJs != null) {
            userJs();
        } else {
            window.location.href = `missing-user-action:${number}`;
        }
    } catch (e) {
        alert(e);
    }
};

globalThis.ankidroid.showHint = function () {
    document.querySelector("a.hint:not([style*='display: none'])")?.click();
};

globalThis.ankidroid.showAllHints = function () {
    document.querySelectorAll("a.hint").forEach(el => el.click());
};

/**
 * @param {KeyboardEvent} event - the onkeydown event of the type answer <input>
 */
globalThis.ankidroid.onTypeAnswerKeyDown = function (event) {
    if (event.key === "Enter") {
        window.location.href = `ankidroid://show-answer`;
    }
};

// ============================================================================
// Input focus listeners
// ============================================================================

(() => {
    /**
     * Checks if the target element is a text input field.
     * @param {Event} event
     * @returns {boolean}
     */
    function isTextInput(event) {
        const target = event.target;
        return target && (target.tagName === "INPUT" || target.tagName === "TEXTAREA");
    }

    document.addEventListener("focusin", event => {
        if (isTextInput(event)) {
            ankidroid.request("focusin");
        }
    });

    document.addEventListener("focusout", event => {
        if (isTextInput(event)) {
            ankidroid.request("focusout");
        }
    });
})();

// ============================================================================
// Gesture detection
// ============================================================================

(() => {
    const MULTI_TOUCH_TIMEOUT = 300;
    const GESTURE_TIMEOUT = 800;
    const TOUCH_SLOP = 10;

    let maxTouchCount = 0,
        touchStartTime = 0,
        exceededSlop = false,
        primaryStartX = 0,
        primaryStartY = 0,
        startScrollX = 0,
        startScrollY = 0,
        startTouches = new Map();

    document.addEventListener(
        "touchstart",
        event => {
            if (event.touches.length > maxTouchCount) {
                maxTouchCount = event.touches.length;
            }
            if (startTouches.size === 0) {
                touchStartTime = Date.now();
                exceededSlop = false;
                const firstTouch = event.changedTouches[0] || event.touches[0];
                primaryStartX = firstTouch.pageX;
                primaryStartY = firstTouch.pageY;
                startScrollX = window.scrollX;
                startScrollY = window.scrollY;
            }
            for (let i = 0; i < event.changedTouches.length; i++) {
                const touch = event.changedTouches[i];
                startTouches.set(touch.identifier, {
                    x: touch.pageX,
                    y: touch.pageY,
                });
            }
        },
        { passive: true },
    );

    document.addEventListener(
        "touchmove",
        event => {
            if (exceededSlop) return;
            for (let i = 0; i < event.changedTouches.length; i++) {
                const touch = event.changedTouches[i];
                const start = startTouches.get(touch.identifier);
                if (start) {
                    const dx = Math.abs(touch.pageX - start.x);
                    const dy = Math.abs(touch.pageY - start.y);
                    if (dx > TOUCH_SLOP || dy > TOUCH_SLOP) {
                        exceededSlop = true;
                        break;
                    }
                }
            }
        },
        { passive: true },
    );

    document.addEventListener(
        "touchcancel",
        () => {
            resetTouches();
        },
        { passive: true },
    );

    document.addEventListener(
        "touchend",
        event => {
            // Only process after the final finger is lifted
            if (event.touches.length > 0) return;

            const touchCount = maxTouchCount;
            const elapsed = Date.now() - touchStartTime;
            const hadMovedPastSlop = exceededSlop;

            // Get primary touch start and end positions before resetting
            const firstChangedTouch = event.changedTouches[0];
            const startX = primaryStartX;
            const startY = primaryStartY;
            const endX = firstChangedTouch ? firstChangedTouch.pageX : startX;
            const endY = firstChangedTouch ? firstChangedTouch.pageY : startY;
            const didScroll = window.scrollX !== startScrollX || window.scrollY !== startScrollY;

            resetTouches();

            if (touchCount > 4 || isTextSelected()) return;

            // Multi-finger detection
            if (touchCount > 1) {
                if (elapsed > MULTI_TOUCH_TIMEOUT || hadMovedPastSlop) {
                    return;
                }
                ankidroid.request("multiFingerTap", { touchCount });
                return;
            }

            if (isInteractable(event)) {
                return;
            }

            if (didScroll || elapsed > GESTURE_TIMEOUT) {
                return;
            }

            // Swipes and tap detection
            ankidroid.request("tapOrSwipe", {
                x: Math.round(endX),
                y: Math.round(endY),
                deltaX: Math.round(endX - startX),
                deltaY: Math.round(endY - startY),
                time: Date.now(),
                scrollDirection: getScrollDirection(event.target),
            });
        },
        { passive: true },
    );

    function resetTouches() {
        maxTouchCount = 0;
        touchStartTime = 0;
        exceededSlop = false;
        primaryStartX = 0;
        primaryStartY = 0;
        startScrollX = 0;
        startScrollY = 0;
        startTouches.clear();
    }

    /**
     * Checks if the target element or its parents are interactive.
     * @param {TouchEvent} event
     * @returns {boolean}
     */
    function isInteractable(event) {
        let node = event.target;
        while (node && node !== document) {
            if (
                node.nodeName === "A" ||
                node.onclick ||
                node.nodeName === "BUTTON" ||
                node.nodeName === "VIDEO" ||
                node.nodeName === "SUMMARY" ||
                node.nodeName === "INPUT" ||
                node.getAttribute("contentEditable") ||
                (node.classList && node.classList.contains("tappable"))
            ) {
                return true;
            }
            node = node.parentNode;
        }
        return false;
    }

    /**
     * Checks if the user is selecting text.
     * @returns {boolean}
     */
    function isTextSelected() {
        return !document.getSelection().isCollapsed;
    }

    /**
     * Checks if an element or its parents are scrollable and returns the direction(s).
     * It traverses up the DOM from the event target, checking the first scrollable ancestor.
     * @param {HTMLElement} target - The element where the touch ended.
     * @returns {'h'|'v'|'hv'|null} - The scroll direction(s) if found, otherwise null.
     */
    function getScrollDirection(target) {
        let node = target;
        while (node && node.nodeType === Node.ELEMENT_NODE) {
            const isRoot = node === document.documentElement || node === document.body;
            const el = isRoot ? document.scrollingElement || document.documentElement : node;
            const style = window.getComputedStyle(el);
            const h =
                (isRoot ? style.overflowX !== "hidden" : style.overflowX === "auto" || style.overflowX === "scroll") &&
                el.scrollWidth > el.clientWidth;
            const v =
                (isRoot ? style.overflowY !== "hidden" : style.overflowY === "auto" || style.overflowY === "scroll") &&
                el.scrollHeight > el.clientHeight;
            if (h || v) return h && v ? "hv" : h ? "h" : "v";
            if (isRoot) return null;
            node = node.parentNode;
        }
        // No scrollable parent was found.
        return null;
    }
})();

// region TEMPORARY
// those functions should be removed once the new API is implemented.
// they only exist in the new study screen so the user is warned that they are not supported.

function taFocus() {
    window.location.href = "signal:typefocus";
}

function showAnswer() {
    window.location.href = "ankidroid://show-answer";
}
function buttonAnswerEase1() {
    window.location.href = "signal:answer_ease1";
}
function buttonAnswerEase2() {
    window.location.href = "signal:answer_ease2";
}
function buttonAnswerEase3() {
    window.location.href = "signal:answer_ease3";
}
function buttonAnswerEase4() {
    window.location.href = "signal:answer_ease4";
}

function reloadPage() {
    window.location.href = "signal:reload_card_html";
}

// endregion
