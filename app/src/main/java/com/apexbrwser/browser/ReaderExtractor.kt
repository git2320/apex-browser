package com.apexbrwser.browser

object ReaderExtractor {
    /**
     * Runs inside the page. It picks the densest article-like container, strips
     * navigation and advertising chrome, and returns the cleaned HTML as JSON.
     */
    const val SCRIPT = """
(function () {
  function visibleText(el) {
    return (el && el.innerText ? el.innerText : '').trim();
  }
  var selectors = 'article, main, [role=main], .post, .entry-content, .article-content, .story-body, #content';
  var candidates = Array.prototype.slice.call(document.querySelectorAll(selectors));
  if (!candidates.length) candidates = [document.body];
  var best = candidates[0];
  var bestScore = -1;
  for (var i = 0; i < candidates.length; i++) {
    var el = candidates[i];
    if (!el) continue;
    var score = visibleText(el).length + el.querySelectorAll('p').length * 140;
    if (score > bestScore) {
      bestScore = score;
      best = el;
    }
  }
  if (!best) return JSON.stringify({ok: false});
  var clone = best.cloneNode(true);
  var junk = clone.querySelectorAll('script,style,noscript,iframe,form,button,input,select,textarea,nav,aside,footer,header,.ad,.ads,.advertisement,.social,.share,.comments,.comment,.sidebar,.related,.newsletter,.cookie,.popup,.modal');
  for (var j = 0; j < junk.length; j++) {
    if (junk[j].parentNode) junk[j].parentNode.removeChild(junk[j]);
  }
  var text = visibleText(clone);
  if (text.length < 200) return JSON.stringify({ok: false});
  var titleMeta = document.querySelector('meta[property="og:title"]');
  var authorMeta = document.querySelector('meta[name="author"]');
  return JSON.stringify({
    ok: true,
    title: (titleMeta && titleMeta.content) || document.title || '',
    byline: (authorMeta && authorMeta.content) || '',
    html: clone.innerHTML,
    textLength: text.length
  });
})();
"""
}
