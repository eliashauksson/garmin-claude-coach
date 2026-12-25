// Paste into the page after each load (javascript_tool), then: await smoke.pages(), await smoke.phone(), await smoke.map3d()
// Each answers {n, bad}, without "?" and "=": Claude in Chrome blocks results that look like query strings.
window.smoke = (() => {
  const sleep = ms => new Promise(r => setTimeout(r, ms)), plain = s => s.replace(/[?=&]/g, ' ').slice(0, 200);
  const tester = w => { // w: this window, or the phone-sized frame
    const d = w.document, errs = [], log = w.console.error, get = w.fetch;
    w.addEventListener('error', e => errs.push('error ' + e.message));
    w.addEventListener('unhandledrejection', e => errs.push('rejection ' + (e.reason?.message || e.reason)));
    w.console.error = (...a) => { errs.push('console ' + a.map(String).join(' ')); log(...a); };
    w.fetch = async (...a) => { const r = await get(...a); if (!r.ok) errs.push(r.status + ' ' + (a[0]?.url || a[0])); return r; };
    const go = async (hash, ms = 1200) => { w.location.hash = hash; await sleep(ms); };
    const href = part => d.querySelector(`main a[href^="#/${part}/"]`)?.getAttribute('href');
    const button = (text, root = d.querySelector('main')) => // in main: the menu has a "Today" too
      [...root.querySelectorAll('button, a, summary')].find(e => e.offsetParent && e.innerText.trim() === text);
    const pages = async () => {
      const all = ['#/', '#/?vital=hrv', '#/trends', '#/plan', '#/plan?view=calendar', '#/plan?view=season', '#/map', '#/peaks', '#/more',
        '#/athlete', '#/coach', '#/settings', '#/settings?tab=claude', '#/metrics', '#/year'], bad = [];
      await go('#/', 2000); all.push(href('activities'), href('day'));
      await go('#/plan'); all.push(href('workouts'));
      const list = all.filter(Boolean); // an empty app has none of the last three
      for (const hash of list) {
        errs.length = 0; await go(hash, hash === '#/map' ? 3000 : 1200);
        const text = d.body.innerText, width = d.documentElement.clientWidth, off = [...new Set(errs)];
        const broken = text.match(/.{0,25}(\bNaN\b|undefined|\{\d\}|Infinity|Could not load|\bnull\b).{0,25}/);
        if (broken && !(d.documentElement.lang === 'de' && broken[1] === 'null')) off.push('text: ' + broken[0]); // "null" is German for zero
        // app.css clips the page, so documentElement.scrollWidth never grows; the body's does
        if (d.body.scrollWidth > width + 1) off.push(`too wide: ${d.body.scrollWidth} in ${width}`);
        if ((d.querySelector('main')?.innerText ?? '').trim().length < 20) off.push('empty');
        if (off.length) bad.push(plain(hash + ' ' + off.join(' / ')));
      }
      return { n: list.length, bad };
    };
    const map3d = async () => {
      errs.length = 0; await go('#/map', 2500); d.querySelector('.map-filters').open = true; await sleep(300); button('3D').click();
      for (let i = 0; i < 30 && !d.querySelector('.map3d')?.__loaded; i++) await sleep(1000);
      await sleep(2500);
      const off = [...new Set(errs)]; if (!d.querySelector('.map3d')?.__loaded) off.push('not loaded after 30 s');
      return { n: 1, bad: off.map(plain) };
    };
    return { errs, sleep, go, button, pages, map3d };
  };
  const phone = async () => { // the window itself stays as it is; the frame stays open for screenshots until the next load
    document.querySelector('#smoke-phone')?.remove();
    const f = Object.assign(document.createElement('iframe'), { id: 'smoke-phone', src: '/?phone' });
    f.style.cssText = 'position:fixed;z-index:99999;left:300px;top:10px;width:398px;height:844px;border:4px solid #888';
    document.body.append(f); await new Promise(r => { f.onload = r; }); await sleep(1500);
    smoke.frame = tester(f.contentWindow); return smoke.frame.pages();
  };
  return { ...tester(window), phone };
})(); 'ready'
