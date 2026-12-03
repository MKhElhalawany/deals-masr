"""Restaurant offers from OFFICIAL websites, read in a real (headless) browser on the CI runner.

Egyptian chains' sites are JavaScript apps: a plain page read sees no offers or prices, so the runner opens each
official offers page in Chromium like a visitor would (robots.txt respected, no login, no CAPTCHA/anti-bot bypass,
a few pages per site, twice a day), collects the visible text, the offer pictures and links, and hands them to
the scan function, which lets the free AI list the offers exactly as the site shows them and stores them.
"""
from __future__ import annotations

import os
import sys
import time
import urllib.robotparser
from urllib.parse import urljoin, urlparse

import httpx

sys.path.insert(0, os.path.dirname(__file__))
import supabase_setup as S  # noqa: E402

UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
_robots: dict[str, urllib.robotparser.RobotFileParser | None] = {}


def allowed(url: str) -> bool:
    u = urlparse(url)
    key = f"{u.scheme}://{u.netloc}"
    if key not in _robots:
        rp = urllib.robotparser.RobotFileParser()
        try:
            r = httpx.get(key + "/robots.txt", headers={"User-Agent": UA}, timeout=10, follow_redirects=True)
            if r.status_code >= 500:
                _robots[key] = None
            else:
                rp.parse(r.text.splitlines() if r.status_code == 200 else [])
                _robots[key] = rp
        except Exception:
            _robots[key] = None
    rp = _robots[key]
    return bool(rp) and rp.can_fetch("*", url)


GRAB = """() => {
  const vis = (e) => { const r = e.getBoundingClientRect(); return r.width > 80 && r.height > 60; };
  const imgs = [...document.images].filter(vis).map(i => ({src: i.currentSrc || i.src, alt: (i.alt || '').slice(0, 80)}))
    .filter(i => i.src && i.src.startsWith('http') && !/\\.svg|sprite|icon|logo|pixel/i.test(i.src));
  // background-image banners (common for offer cards)
  for (const e of document.querySelectorAll('[style*="background-image"]')) {
    const m = (e.getAttribute('style') || '').match(/url\\(["']?([^"')]+)/);
    if (m && vis(e)) imgs.push({src: new URL(m[1], location.href).href, alt: (e.innerText || '').slice(0, 80)});
  }
  const links = [...document.querySelectorAll('a[href]')].map(a => ({href: a.href, text: (a.innerText || '').trim().slice(0, 60)}))
    .filter(l => l.href.startsWith('http'));
  const og = document.querySelector('meta[property="og:image"]')?.content || null;
  const ic = [...document.querySelectorAll('link[rel*="icon"]')].map(l => ({href: l.href, s: parseInt((l.sizes && l.sizes.value || '0').split('x')[0]) || (l.rel.includes('apple') ? 180 : 16)}))
    .filter(l => l.href && l.href.startsWith('http')).sort((a, b) => b.s - a.s)[0];
  return {text: document.body.innerText.slice(0, 9000), imgs: imgs.slice(0, 40), links: links.slice(0, 150), og, icon: ic && ic.s >= 64 ? ic.href : null};
}"""


def main():
    if not S.TOKEN:
        print("no SUPABASE_ACCESS_TOKEN"); return
    from playwright.sync_api import sync_playwright
    ref = S.existing_ref()
    url = f"https://{ref}.supabase.co"
    cron = (S.sql(ref, "select decrypted_secret as s from vault.decrypted_secrets where name = 'scan_cron_secret'") or [{}])[0].get("s")
    print(f"::add-mask::{cron}", flush=True)
    # first make sure every chain's official Egyptian site has been looked up (a few rounds, 4 chains each)
    for _ in range(12):
        left = (S.sql(ref, "select count(*)::int as n from public.restaurant_brands where checked_at is null") or [{}])[0].get("n", 0)
        if not left:
            break
        r = httpx.post(f"{url}/functions/v1/scan", headers={"x-cron-secret": cron}, json={"job": "rest_offers", "n": 4}, timeout=170)
        print(f"site lookup: {left} chains left → {r.status_code} {r.text[:600]}")
    brands = S.sql(ref, "select brand, site, offer_pages from public.restaurant_brands where site is not null order by brand") or []
    with sync_playwright() as p, httpx.Client(timeout=170) as c:
        br = p.chromium.launch()
        ctx = br.new_context(user_agent=UA, locale="ar-EG", viewport={"width": 412, "height": 915}, device_scale_factor=2)
        for b in brands:
            site = b["site"]
            pages = list(dict.fromkeys([site] + [x for x in (b.get("offer_pages") or []) if x]))[:5]
            got, skipped = [], 0
            for pg in pages:
                if not allowed(pg):
                    skipped += 1; continue
                page = ctx.new_page()
                try:
                    page.goto(pg, wait_until="domcontentloaded", timeout=45000)
                    page.wait_for_timeout(6000)                       # let the app load its offers
                    for _ in range(4):                                 # scroll so lazy cards/pictures load
                        page.mouse.wheel(0, 1600); page.wait_for_timeout(900)
                    d = page.evaluate(GRAB)
                    # follow offer links on the same site once (the offers page is often one click away)
                    host = urlparse(site).netloc.replace("www.", "")
                    for l in d["links"]:
                        h = l["href"]
                        if urlparse(h).netloc.replace("www.", "") == host and any(w in (h + " " + l["text"]).lower()
                                for w in ("offer", "deal", "promo", "combo", "عرض", "عروض", "كومبو")) and h not in pages and len(pages) < 6:
                            pages.append(h)
                    d["url"] = page.url
                    got.append(d)
                    if os.environ.get("DEBUG_PAGES"):
                        t = " ".join(d["text"].split())
                        print(f"    · {page.url} · {len(t)} chars · {len(d['imgs'])} pics · {t[:700]}")
                except Exception as e:
                    print(f"  {b['brand']}: {pg} → {type(e).__name__}")
                finally:
                    page.close()
                time.sleep(2)
            if not got:
                print(f"{b['brand']}: nothing readable ({skipped} blocked by robots)"); continue
            r = c.post(f"{url}/functions/v1/scan", headers={"x-cron-secret": cron},
                       json={"job": "rest_offers_ingest", "brand": b["brand"], "pages": got})
            print(f"{b['brand']}: {len(got)} pages read in the browser, {skipped} blocked by robots → {r.status_code} {r.text[:300]}")
            time.sleep(20)                                             # the free AI has a small per-minute budget
        br.close()


if __name__ == "__main__":
    main()
