// Bridge between SHEIN's page and the app (built-in engine): sends what read.js sees, runs "pick" when asked.
(function () {
  var port;
  try { port = browser.runtime.connectNative("browser"); } catch (e) { return; }
  window.DMCAM = { add: function () { port.postMessage({ t: "add" }); }, tapped: function () {} };
  function send() { try { port.postMessage({ t: "read", d: __dmRead(), u: location.href }); } catch (e) {} }
  port.onMessage.addListener(function (m) {
    if (m && m.t === "pick") { try { __dmPick(); } catch (e) {} }
    if (m && m.t === "read") send();
    if (m && m.t === "choose") { try { __dmChoose(m.g, m.o); } catch (e) {} setTimeout(send, 900); setTimeout(send, 1800); }
  });
  function chunk(s) { s = String(s || ""); if (/ChunkLoadError|Loading (CSS )?chunk/.test(s)) port.postMessage({ t: "chunk", m: s.slice(0, 200) }); }
  window.addEventListener("error", function (e) { chunk(e.message); }, true);
  window.addEventListener("unhandledrejection", function (e) { var r = e.reason; chunk(r && (r.name + " " + r.message)); });
  send();
  setInterval(send, 1500);
  // the first seconds: answer the cookie notice as soon as it appears
  var n = 0, fast = setInterval(function () { if (window.__dmCk || ++n > 40) { clearInterval(fast); return; } send(); }, 250);
})();
