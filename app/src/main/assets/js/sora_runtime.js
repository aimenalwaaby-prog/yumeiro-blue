/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 *
 * R28 item 39: the globals a Sora (Sulfur) module expects, on top of provider_runtime.js. Written for
 * Yumeiro from the public module contract (soradocs.readthedocs.io and the SoraDev README: the function
 * names, the JSON they return and the fetchv2(url, headers, method, body) bridge); no Sora code is used.
 * A module is a plain script whose top-level functions (searchResults, extractDetails, extractEpisodes,
 * extractStreamUrl, extractChapters, extractImages, extractText) become globals. Network still goes
 * through the host guard (SRC-2) with the same sandbox limits as every other script source.
 */
(function (G) {
  "use strict";
  var str = function (v) { return v === undefined || v === null ? "" : String(v); };
  var baseFetch = G.fetch;

  function plainHeaders(h) {
    var o = {};
    if (h && typeof h.forEach === "function") h.forEach(function (v, k) { o[k] = v; });
    return o;
  }

  // Sora's answer is used two ways by modules: old ones treat `await fetch(url)` as the body text
  // (JSON.parse(response), response.match(...)), newer ones call response.text() / .json(). A String
  // object with those methods serves both.
  function answer(r, text) {
    var s = new String(text);
    s.ok = r.ok; s.status = r.status; s.url = r.url; s.headers = plainHeaders(r.headers);
    s.text = function () { return Promise.resolve(text); };
    s.json = function () { return Promise.resolve().then(function () { return JSON.parse(text); }); };
    return s;
  }

  function request(url, headers, method, body) {
    var init = { method: str(method || "GET").toUpperCase(), headers: headers || {} };
    if (body !== undefined && body !== null && init.method !== "GET") {
      init.body = typeof body === "string" ? body : JSON.stringify(body);
    }
    return baseFetch(str(url), init).then(function (r) { return r.text().then(function (t) { return answer(r, t); }); });
  }

  G.fetchv2 = function (url, headers, method, body) { return request(url, headers, method, body); };
  G.fetch = function (url, opts) {
    opts = opts || {};
    return request(url, opts.headers, opts.method, opts.body);
  };

  // A module's result may be a JSON string or the value itself; both come back as a value.
  G.__invokeSora = function (fnName, argsJson) {
    var done = false;
    function ok(v) {
      if (done) return; done = true;
      if (typeof v === "string" || v instanceof String) {
        var t = String(v);
        try { v = JSON.parse(t); } catch (e) { v = t; }
      }
      __result(JSON.stringify(v === undefined ? null : v));
    }
    function fail(e) { if (done) return; done = true; __error(G.__errText(e)); }
    Promise.resolve().then(function () {
      var target = G[fnName];
      if (typeof target !== "function") throw new Error(fnName + " is not defined by this module");
      var args = JSON.parse(argsJson || "[]");
      return target.apply(null, Array.isArray(args) ? args : [args]);
    }).then(ok, fail);
  };
})(globalThis);
