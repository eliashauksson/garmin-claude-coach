// Paste into the page after each load (javascript_tool), then: await smoke.agree() (first: it needs a fresh load), await smoke.pages(),
// await smoke.phone(), await smoke.map3d()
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
    const covered = () => { // does the menu cover the text of a notice?
      const menu = d.querySelector('nav.side')?.getBoundingClientRect();
      return !!menu && [...d.querySelectorAll('main > .banner, main > .translating, main > div > .error')].some(e => {
        const text = d.createRange(); text.selectNodeContents(e); const r = text.getBoundingClientRect();
        return r.width && r.left < menu.right && r.right > menu.left && r.top < menu.bottom && r.bottom > menu.top;
      });
    };
    const pages = async () => {
      const all = ['#/', '#/?vital=hrv', '#/trends', '#/plan', '#/plan?view=calendar', '#/plan?view=season', '#/map', '#/peaks', '#/more',
        '#/athlete', '#/coach', '#/settings', '#/settings?tab=claude', '#/metrics', '#/year', '#/wiki',
        ...['training', 'basics', 'running', 'cycling', 'mountain', 'swimming', 'triathlon'].map(p => '#/wiki?p=' + p)], bad = [];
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
        if (covered()) off.push('the menu covers a notice');
        if ([...d.querySelectorAll('main .divider')].some(e => e.children.length === 1 && e.firstElementChild.matches('.lab'))) off.push('a heading with nothing under it');
        if (off.length) bad.push(plain(hash + ' ' + off.join(' / ')));
      }
      return { n: list.length, bad };
    };
    const map3d = async () => {
      errs.length = 0; await go('#/map', 2500); d.querySelector('.map-filters').open = true; await sleep(300); button('3D').click();
      for (let i = 0; i < 30 && !d.querySelector('.map3d')?.__loaded; i++) await sleep(1000);
      await sleep(2500);
      const off = [], m = d.querySelector('.map3d')?.__map, lit = () => m.queryRenderedFeatures({ layers: ['selected'] }).length;
      const pin = d.querySelector('.map3d')?.__loaded && m.queryRenderedFeatures({ layers: ['pin'] })[0];
      if (!d.querySelector('.map3d')?.__loaded) off.push('not loaded after 30 s');
      else if (!pin) off.push('no single pin in view: click one by hand, close its popup, its track must go');
      else { // a pin's popup lights up its track, closing it puts it out
        m.jumpTo({ center: pin.geometry.coordinates, zoom: 12.5 }); await sleep(3000);
        const box = m.getCanvas().getBoundingClientRect(), at = m.project(pin.geometry.coordinates);
        for (const type of ['mousedown', 'mouseup', 'click'])
          m.getCanvas().dispatchEvent(new w.MouseEvent(type, { clientX: box.left + at.x, clientY: box.top + at.y, bubbles: true }));
        await sleep(1500); if (!lit()) off.push('a pin does not light up its track');
        d.querySelector('.maplibregl-popup-close-button')?.click(); await sleep(2000); if (lit()) off.push('the track stays after its popup is closed');
      }
      return { n: 1, bad: [...new Set(errs), ...off].map(plain) };
    };
    const agree = async () => { // do places that show the same thing agree? Changes a planned session and, for a moment, the language.
      const bad = [], asked = [], real = w.fetch, all = q => [...d.querySelectorAll(q)];
      const clean = e => (e?.innerText ?? '').replace(/\s+/g, ' ').trim(), main = () => clean(d.querySelector('main'));
      const minutes = s => { const m = /(\d+)h (\d+)m|(\d+):(\d\d)\b|(\d+)m\b/.exec(s) ?? []; return +(m[5] ?? (m[1] ?? m[3]) * 60 + +(m[2] ?? m[4])); };
      // What the made-up data doesn't have: a missed session, an adjustment with a warning, a map that can't load
      const signal = { key: 'x', id: 'missed-key', severity: 'warn', message: 'Missed Tempo on 2026-12-24: drop it', principle: 'x' };
      const item = { idx: 0, op: 'remove', decision: 'pending', date: '2026-12-24', slot: 'AM', session_id: 'EASY', title: 'x' };
      let stub = url => url === '/api/plan/signals' ? [200, [signal]] : url === '/api/heatmap' ? [500, { error: 'made up' }]
        : url.includes('kind=adjust') ? [200, { id: 1, kind: 'adjust', status: 'ready', signals: [signal], warnings: ['Warned: EASY on 2026-12-24'], response: {}, items: [item] }] : null;
      w.fetch = async (url, ...more) => {
        const made = stub(String(url)); asked.push(String(url));
        return made ? new w.Response(JSON.stringify(made[1]), { status: made[0] }) : real(url, ...more);
      };
      try {
        await go('#/plan', 2000);
        for (const part of ['Missed Tempo on', 'Triggered by: Missed Tempo on', 'Warned: EASY on'])
          if (!main().includes(part)) bad.push(`not shown, load the page anew: ${part}`); else if (main().includes(part + ' 2026-12')) bad.push(`a raw date after: ${part}`);
        await go('#/map', 1500);
        if (!/Could not load/.test(main())) bad.push('the map does not say that it could not load'); else if (covered()) bad.push('the menu covers what the map says');
        stub = () => null;

        await go('#/settings', 1500); button('Deutsch').click(); await sleep(1500); asked.length = 0; await go('#/plan', 1500);
        if (!asked.includes('/api/plan/signals')) bad.push('Plan keeps the texts of the old language');
        await go('#/settings', 1500); button('English').click(); await sleep(1500);

        let done = false; // Claude finishes an adjustment while Today is open; the poll comes after 4 s
        stub = url => url.includes('kind=adjust') ? [200, { id: 1, kind: 'adjust', status: done ? 'closed' : 'running' }] : null;
        await go('#/plan', 1500); done = true; await go('#/', 5000); asked.length = 0; await go('#/plan', 1500);
        if (!asked.includes('/api/plan/signals')) bad.push('Plan is out of date after Claude finished while another page was open');
        stub = () => null;

        await go('#/trends', 2500);
        const [a] = await (await real('/api/activities?limit=1')).json(), time = Math.round((a.training_s ?? a.moving_s ?? a.duration_s) / 60);
        const trends = all('main tr').find(r => r.closest('.card, section')?.innerText.trim().startsWith('Latest activities') && r.querySelector('td'));
        await go('#/', 2500);
        const today = all('.fb-head').find(e => e.querySelector(`a[href="#/activities/${a.id}"]`));
        for (const [where, text] of [['Latest activities', [...trends?.cells ?? []].map(clean).join(' ')], ['Last activity', clean(d.querySelector('.last-activity'))], ['How did it go', clean(today)]])
          if (minutes(text) !== time) bad.push(`${where}: ${time} minutes expected in: ${text}`);

        for (const tile of all('.vital')) {
          const name = clean(tile.querySelector('.lab')).replace(/ \?.*/, ''), value = parseFloat(clean(tile.querySelector('.big')));
          const other = { 'Body Battery now': 'Highest Body Battery of the day' }[name]; // this detail shows another number, and says so
          tile.click(); await sleep(1500);
          const card = clean(d.querySelector('.modal')), latest = parseFloat(card.match(/Latest (\S+)/)?.[1]);
          if (!card.startsWith(other ?? name)) bad.push(`${name}: its detail is missing or has another title: ${card.slice(0, 40)}`);
          else if (!other && latest !== value) bad.push(`${name}: ${value} on the tile, ${latest} in its detail`);
          await go('#/', 400);
        }

        const before = main(); await go('#/plan', 1500);
        const week = all('main .card').find(c => c.querySelector('.week-title')), change = week && (button('Remove', week) ?? button('Undo', week) ?? button('Mark done', week));
        change?.click(); await sleep(1500); await go('#/', 2500);
        const f = Object.assign(d.createElement('iframe'), { src: '/?fresh' });
        f.style.cssText = `position:fixed;left:0;top:0;border:0;width:${w.innerWidth}px;height:${w.innerHeight}px`;
        d.body.append(f); await new Promise(r => { f.onload = r; }); await sleep(3000);
        const fresh = clean(f.contentDocument.querySelector('main')); f.remove();
        if (fresh === before) bad.push('no change in Plan that Today shows: change a session of this week by hand and look at Today');
        else if (main() !== fresh) bad.push('Today is out of date after a change in Plan');
      } finally { w.fetch = real; }
      return { n: 8, bad: bad.map(plain) };
    };
    return { errs, sleep, go, button, pages, map3d, agree };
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
