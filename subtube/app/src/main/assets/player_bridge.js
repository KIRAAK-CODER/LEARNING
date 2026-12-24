(function () {
  if (window.__myTube || location.pathname.indexOf('/embed/') !== 0) return;
  window.__myTube = true;
  // Only the picture and the captions stay. YouTube's title bar, logo, play button, "More videos" and
  // end cards go, because the app draws its own controls. While an ad shows, nothing is hidden.
  var css = 'html:not(.my-tube-ad) #player-controls, html:not(.my-tube-ad) #bottom-sheet-wrapper,' +
    'html:not(.my-tube-ad) #movie_player > *:not(.html5-video-container):not(.ytp-caption-window-container):not(.video-ads):not(.ytp-ad-module){display:none!important}';
  var watched = null;
  function markAd() {
    var m = mp(); if (!m) return;
    var ad = m.classList.contains('ad-showing') || m.classList.contains('ad-interrupting');
    if (document.documentElement.classList.contains('my-tube-ad') !== ad) document.documentElement.classList.toggle('my-tube-ad', ad);
  }
  function style() {
    if (!document.getElementById('my-tube-css') && document.head) {
      var s = document.createElement('style'); s.id = 'my-tube-css'; s.textContent = css; document.head.appendChild(s);
    }
    var m = mp();
    if (m && m !== watched) { watched = m; new MutationObserver(function () { markAd(); send(); }).observe(m, { attributes: true, attributeFilter: ['class'] }); }
    markAd();
  }
  function mp() { return document.getElementById('movie_player'); }
  function tryDo(f, d) { try { var v = f(); return v === undefined || v === null ? d : v; } catch (e) { return d; } }
  // The language details sit under a property whose name changes with every player release.
  function lang(t) {
    for (var k in t) { var v = t[k]; if (v && typeof v === 'object' && typeof v.name === 'string' && 'isDefault' in v) return v; }
    return null;
  }
  function tracks() { return tryDo(function () { return mp().getAvailableAudioTracks(); }, []); }
  function ccList() {
    var l = tryDo(function () { return mp().getOption('captions', 'tracklist', { includeAsr: true }); }, []);
    if (!l.length) l = tryDo(function () { return mp().getAudioTrack().captionTracks; }, []);
    return l;
  }
  function ccId(c) { return c.languageCode + '|' + (c.kind || ''); }
  function info() {
    var m = mp(); if (!m || !m.getAvailableQualityData) return null;
    var now = tryDo(function () { return lang(m.getAudioTrack()); }, null);
    var cc = tryDo(function () { return m.getOption('captions', 'track'); }, {});
    return {
      video: tryDo(function () { return m.getVideoData().video_id; }, ''),
      ad: document.documentElement.classList.contains('my-tube-ad'),
      audio: tracks().map(lang).filter(Boolean).map(function (l) { return { id: l.id, name: l.name, original: !!l.isDefault }; }),
      audioNow: now ? now.id : '',
      quality: tryDo(function () { return m.getAvailableQualityData(); }, []).filter(function (q) { return q.isPlayable !== false; }).map(function (q) { return { id: q.quality, name: q.qualityLabel }; }),
      qualityNow: tryDo(function () { return m.getPlaybackQuality(); }, ''),
      cc: ccList().map(function (c) { return { id: ccId(c), name: c.displayName || c.languageName }; }),
      ccNow: cc && cc.languageCode && tryDo(function () { return m.isSubtitlesOn(); }, true) ? ccId(cc) : ''
    };
  }
  window.__myTubeInfo = info;
  window.__myTubeDo = function (c) {
    var m = mp(); if (!m) return;
    if (c.t === 'audio') { var t = tracks().filter(function (x) { var l = lang(x); return l && l.id === c.id; })[0]; if (t) m.setAudioTrack(t); }
    if (c.t === 'quality') { if (c.id === 'auto') m.setPlaybackQualityRange('auto', 'auto'); else m.setPlaybackQualityRange(c.id, c.id); }
    if (c.t === 'cc') {
      if (!c.id) { m.setOption('captions', 'track', {}); }
      else {
        tryDo(function () { m.loadModule('captions'); });
        var k = ccList().filter(function (x) { return ccId(x) === c.id; })[0];
        if (k) m.setOption('captions', 'track', { languageCode: k.languageCode, kind: k.kind || '' });
      }
    }
    last = ''; send();
  };
  var last = '';
  function send() {
    style();
    if (!window.MyTubeBridge) return;
    if (!window.MyTubeBridge.onmessage) window.MyTubeBridge.onmessage = function (e) { tryDo(function () { window.__myTubeDo(JSON.parse(e.data)); }); };
    var i = tryDo(info, null); if (!i) return;
    var s = JSON.stringify(i); if (s === last) return;
    last = s; window.MyTubeBridge.postMessage(s);
  }
  // The style goes in as early as possible so YouTube's own screen never flashes up.
  document.addEventListener('DOMContentLoaded', send);
  setInterval(send, 800);
})();
