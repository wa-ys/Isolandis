(() => {
  if (document.getElementById('island-banner-filter')) return;
  const style = document.createElement('style');
  style.id = 'island-banner-filter';
  style.textContent = `
    ins.adsbygoogle, [data-ad-slot], .ad-banner, .ad-container, .ad-placement,
    .floating-apk-cta, .sticky-ad, .banner-ad, .floating-ad, .advertisement, [id^="google_ads_iframe"],
    iframe[src*="doubleclick.net"], a[href*="marrergraves.com"], [data-island-promo] {
      display:none !important; pointer-events:none !important;
    }`;
  document.documentElement.append(style);
  const promo = /click this button|block[\s_-]*ads\b|remove[\s_-]*ads\b|adblock(?:er)?[\s_-]*(?:now|install|download)/i;
  function inspect(root) {
    if (!root || root.nodeType !== 1) return;
    const candidates = 'a,button,iframe,img,[style*="fixed"],[role="banner"]';
    function check(e) {
      const text = [e.innerText?.slice(0,120),e.alt,e.title,e.getAttribute('aria-label'),e.getAttribute('src')?.slice(0,160)].join(' ');
      if (!promo.test(text)) return;
      let box=e;
      for (let p=e; p && p!==document.body; p=p.parentElement) {
        if (p.querySelector('video,#player,form')) break;
        if (getComputedStyle(p).position==='fixed' && p.offsetHeight<innerHeight*.48) {box=p;break;}
      }
      if (box!==e || e.matches('a,img,iframe,button')) box.setAttribute('data-island-promo','');
    }
    if(root.matches(candidates)) check(root);
    root.querySelectorAll(candidates).forEach(check);
  }
  inspect(document.body);
  new MutationObserver(rows => {
    for(const row of rows) for(const child of row.addedNodes) inspect(child);
  }).observe(document.documentElement,{childList:true,subtree:true});
})();
