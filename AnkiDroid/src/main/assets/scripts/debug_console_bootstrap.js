"use strict";
(() => {
    const mode = document.documentElement?.dataset?.debugConsole || "none";
    const noop = () => {};
    const LOAD_TIMEOUT_MS = 8000;
    const SOURCES = {
        vconsole: [
            "https://cdn.jsdelivr.net/npm/vconsole@3.15.1/dist/vconsole.min.js?ankidroid_debug=1",
            "https://unpkg.com/vconsole@3.15.1/dist/vconsole.min.js?ankidroid_debug=1",
        ],
        eruda: [
            "https://cdn.jsdelivr.net/npm/eruda@3.4.3/eruda.js?ankidroid_debug=1",
            "https://unpkg.com/eruda@3.4.3/eruda.js?ankidroid_debug=1",
        ],
    };

    function removeDom() {
        document.querySelectorAll("#__vconsole,.vc-switch,#eruda,.eruda-container").forEach(el => el.remove());
    }

    function cleanup() {
        try { globalThis.__ankiVConsole?.destroy?.(); } catch (_) {}
        try { globalThis.vConsole?.destroy?.(); } catch (_) {}
        try { globalThis.eruda?.destroy?.(); } catch (_) {}
        globalThis.__ankiVConsole = null;
        removeDom();
    }

    function scheduleLoad(fn) {
        const run = () => setTimeout(fn, 0);
        if (document.readyState === "complete") run();
        else window.addEventListener("load", run, { once: true });
    }

    function loadWithFallback(urls, idx, onReady) {
        if (idx >= urls.length) return;
        let done = false;
        const s = document.createElement("script");
        s.src = urls[idx];
        s.async = true;
        s.dataset.ankiDebugCdn = mode;
        const fail = () => {
            if (done) return;
            done = true;
            clearTimeout(timer);
            s.onload = s.onerror = null;
            s.remove();
            loadWithFallback(urls, idx + 1, onReady);
        };
        const timer = setTimeout(fail, LOAD_TIMEOUT_MS);
        s.onload = () => {
            if (done) return;
            done = true;
            clearTimeout(timer);
            try { onReady(); } catch (_) {}
        };
        s.onerror = fail;
        (document.head || document.documentElement).appendChild(s);
    }

    cleanup();
    if (mode === "none") {
        globalThis.VConsole = function () { return { destroy: noop, show: noop, hide: noop }; };
        globalThis.eruda = { init: noop, destroy: noop, show: noop, hide: noop };
        return;
    }

    if (mode === "vconsole") {
        globalThis.eruda = { init: noop, destroy: noop, show: noop, hide: noop };
        scheduleLoad(() => loadWithFallback(SOURCES.vconsole, 0, () => {
            const RealVConsole = globalThis.VConsole;
            if (typeof RealVConsole !== "function") return;
            removeDom();
            const inst = new RealVConsole();
            globalThis.__ankiVConsole = inst;
            globalThis.vConsole = inst;
            globalThis.VConsole = function () { return inst; };
        }));
    } else if (mode === "eruda") {
        globalThis.VConsole = function () { return { destroy: noop, show: noop, hide: noop }; };
        scheduleLoad(() => loadWithFallback(SOURCES.eruda, 0, () => {
            const realEruda = globalThis.eruda;
            if (!realEruda || typeof realEruda.init !== "function") return;
            removeDom();
            realEruda.init();
            realEruda.init = noop;
        }));
    }
})();
