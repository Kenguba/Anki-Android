# 删除归档：`AnkiDroid/src/main/assets/scripts`
- 源目录现路径：`AnkiDroid/src/main/assets/scripts`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `card.js`

- 日期：2026-12-20
- 基线版本：`cd9ad9b`（`26.12.20-00001R`）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `ankidroid-cardviewer.js` 与 `js-api.js` 同目录）
- 删除原因：仅被零生产调用方的 `card_template.html` 引用，属经典复习器遗留脚本。
- 原文字节数：7617 B

```js
var resizeDone = false;

/*
  Handle image resizing if the image exceeds the window dimensions.

  If we are using the Chrome engine, add the "chrome" class to the
  body and defer image resizing to pure CSS. The Chrome engine can
  handle image resizing on its own, but for older versions of WebView,
  we do it here.

  If we are resizing with JavaScript, we also account for the CSS zoom
  level applied to the image. If an image is scaled with CSS zoom, the
  dimensions given to us by the browser will not be scaled
  accordingly, giving us only the original dimensions. We have to
  fetch the zoom value and scale the dimensions with it before
  checking if the image exceeds the window bounds.

  If the WebView loads too early on Android <= 2.3 (which happens on
  the first card or regularly with WebView switching enabled), then
  the window dimensions returned to us are 0x0. In this case, we skip
  image resizing and try again after we know the window has fully
  loaded with a method call initiated from Java (onPageFinished).
*/
/* Add the "chrome" class so flashcard.css handles image sizing via pure CSS (minSdk 24 is always Chromium). */
var resizeImages = function () {
    document.body.classList.add("chrome");
    resizeDone = true;
};

/* Tell the app that we no longer want to focus the WebView and should instead return keyboard
 * focus to a native answer input method.
 * Naming subject to change.
 */
function _relinquishFocus() {
    // Clicking on a hint set the Android mouse cursor to a text entry bar, even after navigating
    // away. This fixes the issue.
    document.body.style.cursor = "default";
    window.location.href = "signal:relinquishFocus";
}

/* Tell the app that the input box got focus. See also
 * AbstractFlashcardViewer and CompatV15 */
function taFocus() {
    window.location.href = "signal:typefocus";
}

/*  Call displayCardAnswer() and answerCard() from anki deck template using javascript
 *  See also AbstractFlashcardViewer.
 */
function showAnswer() {
    window.location.href = "signal:show_answer";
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

/* Reload card.html */
function reloadPage() {
    window.location.href = "signal:reload_card_html";
}

/* Inform the app of the current 'type in the answer' value */
function taChange(itag) {
    //#5944 - percent wasn't encoded, but Mandarin was.
    var encodedVal = encodeURI(itag.value);
    window.location.href = "typechangetext:" + encodedVal;
}

/* Look at the text entered into the input box and send the text on a return */
function taKey(itag, e) {
    var keycode;
    if (window.event) {
        keycode = window.event.keyCode;
    } else if (e) {
        keycode = e.which;
    } else {
        return true;
    }

    if (keycode == 13) {
        //#5944 - percent wasn't encoded, but Mandarin was.
        var encodedVal = encodeURI(itag.value);
        window.location.href = "typeentertext:" + encodedVal;
        return false;
    } else {
        return true;
    }
}

window.onload = function () {
    /* If the WebView loads too early on Android <= 4.3 (which happens
       on the first card or regularly with WebView switching enabled),
       the window dimensions returned to us will be default built-in
       values. In this case, issuing a scroll event will force the
       browser to recalculate the dimensions and give us the correct
       values, so we do this every time. This lets us resize images
       correctly. */
    window.scrollTo(0, 0);
    resizeImages();
    window.location.href = "#answer";
};

function _runHook(arr) {
    var promises = [];

    for (var i = 0; i < arr.length; i++) {
        promises.push(arr[i]());
    }

    return Promise.all(promises);
}

var onUpdateHook = [];
var onShownHook = [];

var onPageFinished = function () {
    if (!resizeDone) {
        resizeImages();
        /* Re-anchor to answer after image resize since the point changes */
        if (document.getElementById("answer")) {
            window.location.href = "#answer";
        }
    }

    var card = document.querySelector(".card");

    var typedElement = document.getElementsByName("typed")[0];

    _runHook(onUpdateHook)
        .then(() => {
            if (window.MathJax != null) {
                /* Anki-Android adds mathjax-needs-to-render" as a class to the card when
                   it detects both \( and \) or \[ and \].

                   This does not control *loading* MathJax, but rather controls whether or not MathJax
                   renders content.  We hide all the content until MathJax renders, because otherwise
                   the content loads, and has to reflow after MathJax renders, and it's unsightly.
                   However, if we hide all the content every time, folks don't like the repainting after
                   every question or answer.  This is a middle-ground, where there is no repainting due to
                   MathJax on non-MathJax cards, and on MathJax cards, there is a small flicker, but there's
                   no reflowing because the content only shows after MathJax has rendered. */

                if (card.classList.contains("mathjax-needs-to-render")) {
                    return MathJax.startup.promise
                        .then(() => MathJax.typesetPromise([card]))
                        .then(() => card.classList.remove("mathjax-needs-to-render"));
                }
            }
        })
        .then(() => card.classList.add("mathjax-rendered"))
        .then(() => {
            // Focus if the element contains the attribute
            if (typedElement && typedElement.getAttribute("data-focus") === "true") {
                typedElement.focus();
            }
        })
        .then(() => _runHook(onShownHook));
};

/* Add function 2 hook to function 1.
 * Function 2 should be `(arg: Object) => void`;  `arg` will be an Object returned from `JSON.parse`
 */
function addHook(fn1, fn2) {
    if (fn1 === "ankiSearchCard") {
        searchCardHook.push(fn2);
    }
    if (fn1 === "ankiSttResult") {
        speechToTextHook.push(fn2);
    }
}

let searchCardHook = [];
function ankiSearchCard(result) {
    if (!searchCardHook) {
        return;
    }

    result = JSON.parse(result);
    for (var i = 0; i < searchCardHook.length; i++) {
        searchCardHook[i](result);
    }
}

// hook for getting speech to text result in callback method
let speechToTextHook = [];
function ankiSttResult(result) {
    if (!speechToTextHook) {
        return;
    }
    result = JSON.parse(result);
    result.value = JSON.parse(result.value);
    for (var i = 0; i < speechToTextHook.length; i++) {
        speechToTextHook[i](result);
    }
}

function showHint() {
    var hints = document.querySelectorAll("a.hint");
    for (var i = 0; i < hints.length; i++) {
        if (hints[i].style.display != "none") {
            hints[i].click();
            break;
        }
    }
}

function showAllHints() {
    document.querySelectorAll("a.hint").forEach(el => {
        el.click();
    });
}

function userAction(number) {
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
}
```

## `ankidroid-reviewer.js（重复旧 jsApiList / AnkiDroidJS 占位桩）`

- 日期：2026-12-20
- 基线版本：`cd9ad9b`（`26.12.20-00001R`）
- 状态：已归档
- 原位置锚点：前邻 `function reloadPage() { ... }`，后邻文件末尾 `// endregion`
- 删除原因：与 `ReviewerFragment.kt:152` 同批注入的 `scripts/js-api.js` 重复在顶层声明 `const jsApiList` 与 `class AnkiDroidJS`，导致 `js-api.js` 报 SyntaxError 中止执行。
- 原文字节数：2962 B

```txt
const jsApiList = {
    ankiGetNewCardCount: "newCardCount",
    ankiGetLrnCardCount: "lrnCardCount",
    ankiGetRevCardCount: "revCardCount",
    ankiGetETA: "eta",
    ankiGetCardMark: "cardMark",
    ankiGetCardFlag: "cardFlag",
    ankiGetNextTime1: "nextTime1",
    ankiGetNextTime2: "nextTime2",
    ankiGetNextTime3: "nextTime3",
    ankiGetNextTime4: "nextTime4",
    ankiGetCardReps: "cardReps",
    ankiGetCardInterval: "cardInterval",
    ankiGetCardFactor: "cardFactor",
    ankiGetCardMod: "cardMod",
    ankiGetCardId: "cardId",
    ankiGetCardNid: "cardNid",
    ankiGetCardType: "cardType",
    ankiGetCardDid: "cardDid",
    ankiGetCardLeft: "cardLeft",
    ankiGetCardODid: "cardODid",
    ankiGetCardODue: "cardODue",
    ankiGetCardQueue: "cardQueue",
    ankiGetCardLapses: "cardLapses",
    ankiGetCardDue: "cardDue",
    ankiIsInFullscreen: "isInFullscreen",
    ankiIsTopbarShown: "isTopbarShown",
    ankiIsInNightMode: "isInNightMode",
    ankiIsDisplayingAnswer: "isDisplayingAnswer",
    ankiGetDeckName: "deckName",
    ankiIsActiveNetworkMetered: "isActiveNetworkMetered",
    ankiTtsFieldModifierIsAvailable: "ttsFieldModifierIsAvailable",
    ankiTtsIsSpeaking: "ttsIsSpeaking",
    ankiTtsStop: "ttsStop",
    ankiBuryCard: "buryCard",
    ankiBuryNote: "buryNote",
    ankiSuspendCard: "suspendCard",
    ankiSuspendNote: "suspendNote",
    ankiAddTagToCard: "addTagToCard",
    ankiResetProgress: "resetProgress",
    ankiMarkCard: "markCard",
    ankiToggleFlag: "toggleFlag",
    ankiSearchCard: "searchCard",
    ankiSearchCardWithCallback: "searchCardWithCallback",
    ankiTtsSpeak: "ttsSpeak",
    ankiTtsSetLanguage: "ttsSetLanguage",
    ankiTtsSetPitch: "ttsSetPitch",
    ankiTtsSetSpeechRate: "ttsSetSpeechRate",
    ankiEnableHorizontalScrollbar: "enableHorizontalScrollbar",
    ankiEnableVerticalScrollbar: "enableVerticalScrollbar",
    ankiSetCardDue: "setCardDue",
    ankiShowNavigationDrawer: "showNavigationDrawer",
    ankiShowOptionsMenu: "showOptionsMenu",
    ankiShowToast: "showToast",
    ankiShowAnswer: "showAnswer",
    ankiAnswerEase1: "answerEase1",
    ankiAnswerEase2: "answerEase2",
    ankiAnswerEase3: "answerEase3",
    ankiAnswerEase4: "answerEase4",
    ankiSttSetLanguage: "sttSetLanguage",
    ankiSttStart: "sttStart",
    ankiSttStop: "sttStop",
    ankiAddTagToNote: "addTagToNote",
    ankiSetNoteTags: "setNoteTags",
    ankiGetNoteTags: "getNoteTags",
};

class AnkiDroidJS {
    constructor({ developer, version }) {
        this.developer = developer;
        this.version = version;
    }

    handleRequest = (endpoint, data) => {
        // route all methods to `signal` so the warning is shown
        window.location.href = "signal:jsapi";
    };
}

Object.keys(jsApiList).forEach(method => {
    AnkiDroidJS.prototype[method] = async function (data) {
        const endpoint = jsApiList[method];
        return this.handleRequest(endpoint, data);
    };
});
// endregion
```
