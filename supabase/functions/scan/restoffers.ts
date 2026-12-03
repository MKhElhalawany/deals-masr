// Restaurant offers — ONLY from each restaurant's official website.
// 1) the official site is found once on Google Egypt (its domain must carry the brand's name) and kept;
// 2) once a week the offer pages on that site are found (site: search + the site's own links that say offers/deals);
// 3) every run, those pages are read (only where robots.txt allows) and the free AI lists the offers exactly as the
//    site shows them: title, what's inside, price, old price, the offer picture and the link. Nothing is invented:
//    an offer needs a price written on the page and a picture/link from that same site.
import { Robots } from "../_shared/robots.ts";
import { gemini, type Turn } from "../_shared/gemini.ts";

type Rest = (method: string, path: string, body?: unknown, prefer?: string) => Promise<any>;

/** big chains in Egypt: brand, Arabic name, words its official domain must contain, a known site when we have it */
export const BRANDS: { brand: string; ar: string; dom: RegExp; site?: string }[] = [
  { brand: "KFC", ar: "كنتاكي", dom: /kfc/i },
  { brand: "McDonald's", ar: "ماكدونالدز", dom: /mcdonalds|mcdelivery/i, site: "https://mcdonalds.eg" },
  { brand: "Pizza Hut", ar: "بيتزا هت", dom: /pizzahut/i, site: "https://www.egypt.pizzahut.me" },
  { brand: "Hardee's", ar: "هارديز", dom: /hardees/i },
  { brand: "Burger King", ar: "برجر كينج", dom: /burgerking|bk/i },
  { brand: "Domino's", ar: "دومينوز", dom: /dominos/i },
  { brand: "Papa John's", ar: "بابا جونز", dom: /papajohns/i },
  { brand: "Buffalo Burger", ar: "بافلو برجر", dom: /buffalo/i },
  { brand: "Cook Door", ar: "كوك دور", dom: /cookdoor/i },
  { brand: "Mo'men", ar: "مؤمن", dom: /momen/i },
  { brand: "Bazooka", ar: "بازوكا", dom: /bazooka/i },
  { brand: "Wimpy", ar: "ويمبي", dom: /wimpy/i },
  { brand: "Chicken Fil", ar: "تشيكن فيل", dom: /chickenfil/i },
  { brand: "Willy's Kitchen", ar: "ويليز كيتشن", dom: /willys/i },
  { brand: "Little Caesars", ar: "ليتل سيزرز", dom: /littlecaesars/i },
  { brand: "Texas Chicken", ar: "تكساس تشيكن", dom: /texaschicken/i },
  { brand: "Popeyes", ar: "بوبايز", dom: /popeyes/i },
  { brand: "Subway", ar: "صب واي", dom: /subway/i },
  { brand: "Dunkin'", ar: "دانكن", dom: /dunkin/i },
  { brand: "Abou Tarek", ar: "كشري أبو طارق", dom: /aboutarek|abou-?tarek/i },
  { brand: "Hadramout Antar", ar: "حضرموت عنتر", dom: /hadramout|antar/i },
  { brand: "Zooba", ar: "زوبا", dom: /zooba/i },
  { brand: "Gad", ar: "جاد", dom: /gad/i },
  { brand: "Sbarro", ar: "سبارو", dom: /sbarro/i },
  { brand: "Shawarma El Reem", ar: "شاورما الريم", dom: /reem/i },
  { brand: "El Tabei El Domyati", ar: "التابعي الدمياطي", dom: /tabei|eltabei/i },
  { brand: "Koshary El Tahrir", ar: "كشري التحرير", dom: /tahrir/i },
  { brand: "Mandarine Koueider", ar: "مندرين قويدر", dom: /koueider/i },
  { brand: "El Abd", ar: "حلواني العبد", dom: /elabd|el-abd/i },
  { brand: "Cinnabon", ar: "سينابون", dom: /cinnabon/i },
  { brand: "Krispy Kreme", ar: "كريسبي كريم", dom: /krispykreme/i },
  { brand: "Starbucks", ar: "ستاربكس", dom: /starbucks/i },
  { brand: "Costa Coffee", ar: "كوستا", dom: /costa/i },
  { brand: "Cilantro", ar: "سيلانترو", dom: /cilantro/i },
  { brand: "Spectra", ar: "سبكترا", dom: /spectra/i },
  { brand: "Chili's", ar: "تشيليز", dom: /chilis/i },
  { brand: "TGI Fridays", ar: "تي جي آي فرايدايز", dom: /tgifridays|fridays/i },
  { brand: "Johnny Rockets", ar: "جوني روكتس", dom: /johnnyrockets/i },
  { brand: "Pizza King", ar: "بيتزا كينج", dom: /pizzaking/i },
  { brand: "Smash", ar: "سماش", dom: /smash/i },
  { brand: "Mince", ar: "مينس", dom: /mince/i },
  { brand: "Prego", ar: "بريجو", dom: /prego/i },
  { brand: "Kazouza", ar: "كازوزا", dom: /kazouza/i },
  { brand: "Fasahet Somaya", ar: "فسحة سمية", dom: /somaya/i },
  { brand: "El Dahan", ar: "الدهان", dom: /eldahan/i, site: "https://www.eldahan.com" },
  { brand: "Roma Pizza", ar: "روما بيتزا", dom: /roma/i },
  { brand: "Bremer", ar: "بريمر", dom: /bremer/i },
  { brand: "Andrea", ar: "أندريا", dom: /andrea/i },
  { brand: "Lord of the Wings", ar: "لورد أوف ذا وينجز", dom: /lordofthewings|lotw/i },
];

const UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
const NOT_OFFICIAL = /talabat|elmenus|otlob|facebook|instagram|tiktok|youtube|twitter|x\.com|wikipedia|yellowpages|tripadvisor|apps\.apple|play\.google|linkedin|zomato|ubereats|menu|wanderlog|cairo360|enterprise/i;
const OFFERISH = /offer|deal|promo|combo|bundle|عرض|عروض|خصم|كومبو|وفر/i;

const serper = async (q: string) => {
  const key = Deno.env.get("SERPER_API_KEY");
  if (!key) return [];
  const r = await fetch("https://google.serper.dev/search", { method: "POST", signal: AbortSignal.timeout(8000),
    headers: { "X-API-KEY": key, "Content-Type": "application/json" }, body: JSON.stringify({ q, gl: "eg", hl: "ar", num: 10 }) })
    .then((x) => x.ok ? x.json() : null).catch(() => null);
  return (r?.organic ?? []) as { link: string; title: string; snippet?: string }[];
};

const robotsCache = new Map<string, Robots>();
async function allowed(url: string): Promise<boolean> {
  const u = new URL(url);
  let rb = robotsCache.get(u.host);
  if (!rb) {
    const r = await fetch(`${u.origin}/robots.txt`, { signal: AbortSignal.timeout(5000), headers: { "User-Agent": UA } }).catch(() => null);
    if (!r || r.status >= 500) return false;          // unknown rules: don't read
    rb = new Robots(r.ok ? await r.text() : "");
    robotsCache.set(u.host, rb);
  }
  return rb.ok(url);
}

async function getPage(url: string): Promise<{ html: string; url: string } | null> {
  if (!(await allowed(url).catch(() => false))) return null;
  const r = await fetch(url, { signal: AbortSignal.timeout(12000), redirect: "follow",
    headers: { "User-Agent": UA, "Accept-Language": "ar-EG,ar;q=0.9,en;q=0.8", Accept: "text/html,application/xhtml+xml" } }).catch(() => null);
  if (!r?.ok || !/html/i.test(r.headers.get("content-type") ?? "")) return null;
  return { html: (await r.text()).slice(0, 3_000_000), url: r.url || url };
}

const abs = (src: string, base: string) => { try { return new URL(src, base).toString(); } catch { return null; } };

/** what the AI gets from a page: visible text, the pictures (src + alt), links, and embedded JSON (Next.js / JSON-LD) */
function digest(html: string, base: string) {
  const imgs = [...html.matchAll(/<img\b[^>]*>/gi)].map((m) => {
    const tag = m[0];
    const src = tag.match(/\b(?:data-src|src)="([^"]+)"/i)?.[1];
    return src ? { src: abs(src, base), alt: (tag.match(/\balt="([^"]*)"/i)?.[1] ?? "").slice(0, 80) } : null;
  }).filter((x): x is { src: string; alt: string } => !!x?.src && !/\.svg|sprite|icon|logo|pixel|1x1/i.test(x.src)).slice(0, 40);
  const links = [...html.matchAll(/<a\b[^>]*href="([^"#]+)"[^>]*>([\s\S]{0,200}?)<\/a>/gi)]
    .map((m) => ({ href: abs(m[1], base), text: m[2].replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim().slice(0, 60) }))
    .filter((l) => l.href && l.href.startsWith("http")).slice(0, 150);
  const json = [...html.matchAll(/<script[^>]*(?:application\/ld\+json|id="__NEXT_DATA__"|id="__NUXT_DATA__")[^>]*>([\s\S]*?)<\/script>/gi)]
    .map((m) => m[1]).join("\n").slice(0, 8_000);
  const text = html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>|<noscript[\s\S]*?<\/noscript>/gi, " ")
    .replace(/<(br|\/p|\/li|\/h\d|\/div|\/section|\/article)[^>]*>/gi, "\n").replace(/<[^>]+>/g, " ")
    .replace(/&nbsp;/g, " ").replace(/&amp;/g, "&").replace(/[ \t]+/g, " ").replace(/\n\s*\n+/g, "\n").trim().slice(0, 9_000);
  const og = html.match(/property="og:image"\s+content="([^"]+)"/i)?.[1] ?? null;
  return { imgs, links, json, text, og };
}

async function findSite(b: (typeof BRANDS)[number]): Promise<string | null> {
  if (b.site) return b.site;
  const hits = [...await serper(`${b.brand} مصر الموقع الرسمي`), ...await serper(`${b.ar} مصر اطلب اونلاين`)];
  for (const h of hits) {
    try {
      const u = new URL(h.link);
      // the Egyptian site only: an .eg domain, or "egypt"/"eg" in the address (not the US / Gulf site of the brand)
      const eg = /\.eg$/.test(u.host) || /egypt/i.test(u.host) || /^\/(en-|ar-)?eg(ypt)?(\/|$)|^\/(ar|en)\/eg(\/|$)/i.test(u.pathname);
      if (b.dom.test(u.host) && !NOT_OFFICIAL.test(u.host) && eg) return /egypt|\/eg/i.test(u.pathname) ? u.origin + u.pathname.replace(/\/$/, "") : u.origin;
    } catch { /* next */ }
  }
  return null;
}

async function findOfferPages(site: string, b: (typeof BRANDS)[number]): Promise<string[]> {
  const host = new URL(site).host.replace(/^www\./, "");
  const pages = new Set<string>();
  for (const h of await serper(`site:${host} عروض OR offers OR deals`)) {
    try { if (new URL(h.link).host.replace(/^www\./, "") === host) pages.add(h.link); } catch { /* skip */ }
  }
  const home = await getPage(site);
  if (home) {
    for (const l of digest(home.html, home.url).links)
      try { if (new URL(l.href!).host.replace(/^www\./, "") === host && OFFERISH.test(`${l.href} ${l.text}`)) pages.add(l.href!); } catch { /* skip */ }
    pages.add(home.url);   // home pages often carry the offers banner too
  }
  for (const p of ["/offers", "/deals", "/en/offers", "/ar/offers", "/promotions"]) pages.add(site.replace(/\/$/, "") + p);
  return [...pages].slice(0, 8);
}

const idOf = async (s: string) => [...new Uint8Array(await crypto.subtle.digest("SHA-1", new TextEncoder().encode(s)))]
  .slice(0, 10).map((x) => x.toString(16).padStart(2, "0")).join("");

type Digest = { imgs: { src: string; alt: string }[]; links: { href: string | null; text: string }[]; json: string; text: string; og: string | null };

async function offersFromPage(b: (typeof BRANDS)[number], page: { html: string; url: string }) {
  return offersFromDigest(b, digest(page.html, page.url), page.url);
}

async function offersFromDigest(b: (typeof BRANDS)[number], d: Digest, pageUrl: string) {
  const page = { url: pageUrl };
  if (d.text.length < 200 && d.json.length < 200) return [];
  const g = await gemini("You read a restaurant's OFFICIAL website page and list its current OFFERS / deals / combos / promotions " +
    "(things with a special price or a bundle) — not the normal menu. Use only what the page shows: never invent anything. " +
    'Reply JSON {"offers":[{"title":"offer name as on the site","items":"what the offer contains, in Arabic","price":number EGP,' +
    '"old_price":number or null (only if the page shows the price before the discount),"image":"one of the given image URLs that shows this offer or null",' +
    '"url":"the link on the page for this offer or null"}]}. Skip an offer if the page shows no price for it. ' +
    'If the page has no offers reply {"offers":[]}.',
    [{ role: "user", text: JSON.stringify({ restaurant: `${b.brand} (${b.ar})`, page: page.url, text: d.text, images: d.imgs,
      links: d.links.filter((l) => OFFERISH.test(`${l.href} ${l.text}`)).slice(0, 40), embedded_json: d.json }) }],
    { json: true, maxTokens: 3000, temperature: 0, timeoutMs: 55_000 });
  if (!g) return null;   // AI busy: try later, don't drop offers
  let list: any[] = [];
  try { list = JSON.parse(g.text).offers ?? []; } catch { return null; }
  const imgSet = new Set(d.imgs.map((i) => i.src));
  const site = new URL(page.url).host.replace(/^www\./, "");
  const sameSite = (u: string | null) => { try { return !!u && new URL(u).host.replace(/^www\./, "").endsWith(site.split(".").slice(-2).join(".")); } catch { return false; } };
  const out = [];
  for (const o of list.slice(0, 30)) {
    const price = Number(o.price), old = Number(o.old_price);
    const title = String(o.title ?? "").trim().slice(0, 120);
    if (!title || !(price > 0 && price < 20000)) continue;
    // the picture must be one the page itself shows (or the page's own share picture); the link must be on the official site
    const image = typeof o.image === "string" && (imgSet.has(o.image) || o.image === d.og) ? o.image : null;
    const url = typeof o.url === "string" && sameSite(o.url) ? o.url : page.url;
    out.push({ id: await idOf(`${b.brand}|${title.toLowerCase()}|${price}`), brand: b.brand, title, items: String(o.items ?? "").slice(0, 400) || null,
      price, old_price: old > price ? old : null, image: image ?? d.og, url, seen_at: new Date().toISOString(), active: true });
  }
  return out;
}

export async function runRestaurantOffers(rest: Rest, n = 2): Promise<Record<string, unknown>> {
  // make sure every brand has a row, then take the ones checked longest ago
  await rest("POST", "restaurant_brands", BRANDS.map((b) => ({ brand: b.brand, brand_ar: b.ar })), "return=minimal,resolution=ignore-duplicates");
  const rows: any[] = await rest("GET", `restaurant_brands?select=*&order=checked_at.asc.nullsfirst&limit=${n}`, undefined, "");
  const report: Record<string, string> = {};
  for (const row of rows ?? []) {
    const b = BRANDS.find((x) => x.brand === row.brand);
    if (!b) continue;
    let site: string | null = row.site, pages: string[] = row.offer_pages ?? [];
    const patch: Record<string, unknown> = { checked_at: new Date().toISOString() };
    try {
      if (!site) { site = await findSite(b); patch.site = site; if (site) patch.logo = `https://www.google.com/s2/favicons?sz=128&domain=${new URL(site).host}`; }
      if (!site) { patch.last_result = "official site not found"; continue; }
      if (!pages.length || !row.pages_at || Date.now() - Date.parse(row.pages_at) > 7 * 86400_000) {
        pages = await findOfferPages(site, b); patch.offer_pages = pages; patch.pages_at = new Date().toISOString();
      }
      const found = new Map<string, any>();
      let read = 0, blocked = 0, aiBusy = false;
      // read every page (cheap), then send only the 2 most offer-like ones to the free AI (its per-minute budget is small)
      const got: { html: string; url: string; score: number }[] = [];
      for (const p of pages) {
        const page = await getPage(p);
        if (!page) { blocked++; continue; }
        read++;
        const t = page.html.replace(/<[^>]+>/g, " ");
        const score = (t.match(/\d{2,5}(?:[.,]\d{1,2})?\s*(?:ج\.?م|جنيه|EGP|LE|L\.E)|(?:EGP|LE|ج\.?م)\s*\d{2,5}/gi) ?? []).length * 2 +
          (t.match(/عرض|عروض|offer|deal|combo|كومبو|وفر|save/gi) ?? []).length;
        if (score >= 4) got.push({ ...page, score });
      }
      for (const page of got.sort((x, y) => y.score - x.score).slice(0, 2)) {
        const offers = await offersFromPage(b, page);
        if (offers === null) { aiBusy = true; break; }
        for (const o of offers) if (!found.has(o.id) || (!found.get(o.id).image && o.image)) found.set(o.id, o);
      }
      if (found.size) await rest("POST", "restaurant_offers", [...found.values()], "return=minimal,resolution=merge-duplicates");
      // offers the site no longer shows are switched off (only after a full, successful read)
      if (!aiBusy && got.length > 0) {   // never switch off what the browser reader found when this plain read saw no prices
        const keep = [...found.keys()];
        await rest("PATCH", `restaurant_offers?brand=eq.${encodeURIComponent(b.brand)}&via=eq.site&active=eq.true&seen_at=lt.${encodeURIComponent(new Date(Date.now() - 48 * 3600_000).toISOString())}` +
          (keep.length ? `&id=not.in.(${keep.join(",")})` : ""), { active: false });
      }
      patch.last_result = `${pages.length} pages, ${read} read, ${blocked} not readable (robots/missing), ${got.length} with prices${aiBusy ? ", AI busy" : ""}, ${found.size} offers`;
      if (aiBusy) patch.checked_at = null;   // AI was busy: this brand goes first next time
    } catch (e) {
      patch.last_result = `error: ${String(e).slice(0, 120)}`;
    } finally {
      report[b.brand] = String(patch.last_result ?? "");
      await rest("PATCH", `restaurant_brands?brand=eq.${encodeURIComponent(b.brand)}`, patch).catch(() => {});
    }
  }
  return report;
}

const priceScore = (t: string) => (t.match(/\d{2,5}(?:[.,]\d{1,2})?\s*(?:ج\.?م|جنيه|EGP|LE|L\.E)|(?:EGP|LE|ج\.?م)\s*\d{2,5}/gi) ?? []).length * 2 +
  (t.match(/عرض|عروض|offer|deal|combo|كومبو|وفر|save/gi) ?? []).length;

const b64 = async (url: string): Promise<{ mime: string; data: string } | null> => {
  const r = await fetch(url, { signal: AbortSignal.timeout(8000), headers: { "User-Agent": UA } }).catch(() => null);
  if (!r?.ok) return null;
  const mime = (r.headers.get("content-type") ?? "").split(";")[0];
  if (!/^image\/(jpeg|png|webp)$/.test(mime)) return null;
  const buf = new Uint8Array(await r.arrayBuffer());
  if (buf.length < 8000 || buf.length > 3_000_000) return null;   // too small = icon; too big for the free AI
  let bin = ""; for (let i = 0; i < buf.length; i += 0x8000) bin += String.fromCharCode(...buf.subarray(i, i + 0x8000));
  return { mime, data: btoa(bin) };
};

/** Offer banners: most official sites show the offer as a picture (name, contents and price drawn in it).
 *  The free AI reads each picture; only pictures that clearly show an offer WITH a price become offers. */
async function offersFromBanners(b: (typeof BRANDS)[number], pics: { src: string; alt: string; page: string }[]) {
  // the bigger pictures first (banners), at most 12 per run
  const imgs = (await Promise.all(pics.slice(0, 24).map(async (p) => ({ ...p, img: await b64(p.src) }))))
    .filter((p) => p.img).sort((x, y) => y.img!.data.length - x.img!.data.length).slice(0, 12);
  if (!imgs.length) return [];
  const turns: Turn[] = imgs.map((p, i) => ({ role: "user" as const, text: `Picture ${i}${p.alt ? ` (alt: ${p.alt})` : ""}:`, image: p.img! }));
  turns.push({ role: "user", text: `These pictures are from the official website of ${b.brand} (${b.ar}) in Egypt. For each picture that is an ` +
    "OFFER / deal / combo / promotion banner with a price written on it, read it exactly. Reply JSON " +
    '{"offers":[{"pic":number,"title":"offer name as written","items":"what it contains, in Arabic","price":number EGP,"old_price":number or null}]}. ' +
    "Skip pictures with no price, plain food photos, logos and app adverts. Never guess a number you cannot read." });
  const g = await gemini("You read restaurant offer banners precisely. Prices are in Egyptian pounds; Arabic digits ٠-٩ count.", turns,
    { json: true, maxTokens: 2000, temperature: 0, timeoutMs: 55_000 });
  if (!g) return null;
  let list: any[] = [];
  try { list = JSON.parse(g.text).offers ?? []; } catch { return null; }
  const out = [];
  for (const o of list) {
    const p = imgs[Number(o.pic)];
    const price = Number(o.price), old = Number(o.old_price);
    const title = String(o.title ?? "").trim().slice(0, 120);
    if (!p || !title || !(price > 0 && price < 20000)) continue;
    out.push({ id: await idOf(`${b.brand}|${p.src}`), brand: b.brand, title, items: String(o.items ?? "").slice(0, 400) || null,
      price, old_price: old > price ? old : null, image: p.src, url: p.page, seen_at: new Date().toISOString(), active: true });
  }
  return out;
}

/** pages the CI runner read in a real browser (official site only) → offers */
export async function ingestBrowserPages(rest: Rest, brand: string, pages: any[]): Promise<Record<string, unknown>> {
  const b = BRANDS.find((x) => x.brand === brand);
  const row = (await rest("GET", `restaurant_brands?select=site&brand=eq.${encodeURIComponent(brand)}`, undefined, ""))?.[0];
  if (!b || !row?.site) return { error: "unknown brand" };
  const siteHost = new URL(row.site).host.replace(/^www\./, "").split(".").slice(-3).join(".");
  const ok = (pages ?? []).filter((p) => { try { return new URL(String(p.url)).host.includes(siteHost.split(".")[0]); } catch { return false; } })
    .map((p) => ({ url: String(p.url), d: { text: String(p.text ?? "").slice(0, 9000), json: "", og: typeof p.og === "string" ? p.og : null,
      imgs: (Array.isArray(p.imgs) ? p.imgs : []).filter((i: any) => typeof i?.src === "string").slice(0, 40).map((i: any) => ({ src: i.src, alt: String(i.alt ?? "") })),
      links: (Array.isArray(p.links) ? p.links : []).slice(0, 150).map((l: any) => ({ href: String(l.href ?? ""), text: String(l.text ?? "") })) } as Digest }))
    .map((p) => ({ ...p, score: priceScore(p.d.text) })).filter((p) => p.score >= 4).sort((x, y) => y.score - x.score).slice(0, 2);
  const found = new Map<string, any>();
  let aiBusy = false;
  for (const p of ok) {
    const offers = await offersFromDigest(b, p.d, p.url);
    if (offers === null) { aiBusy = true; break; }
    for (const o of offers) if (!found.has(o.id) || (!found.get(o.id).image && o.image)) found.set(o.id, o);
  }
  // no offers in the page text → read the offer banners (pictures) of the offers pages
  let banners = 0;
  if (!found.size && !aiBusy) {
    const seen = new Set<string>();
    const pics = (pages ?? []).filter((p) => { try { return new URL(String(p.url)).host.includes(siteHost.split(".")[0]); } catch { return false; } })
      .sort((x, y) => Number(OFFERISH.test(String(y.url))) - Number(OFFERISH.test(String(x.url))))
      .flatMap((p) => (Array.isArray(p.imgs) ? p.imgs : []).map((i: any) => ({ src: String(i?.src ?? ""), alt: String(i?.alt ?? ""), page: String(p.url) })))
      .filter((i) => i.src.startsWith("https://") && !seen.has(i.src) && seen.add(i.src) && !/logo|icon|app-?store|play|badge|flag/i.test(i.src + i.alt));
    const got = await offersFromBanners(b, pics);
    if (got === null) aiBusy = true;
    else { banners = pics.length; for (const o of got) found.set(o.id, o); }
  }
  if (found.size) await rest("POST", "restaurant_offers", [...found.values()], "return=minimal,resolution=merge-duplicates");
  if (!aiBusy && (ok.length || banners)) {
    const keep = [...found.keys()];
    await rest("PATCH", `restaurant_offers?brand=eq.${encodeURIComponent(brand)}&via=eq.site&active=eq.true&seen_at=lt.${encodeURIComponent(new Date(Date.now() - 48 * 3600_000).toISOString())}` + (keep.length ? `&id=not.in.(${keep.join(",")})` : ""), { active: false });
  }
  const icon = (pages ?? []).map((p) => p?.icon).find((x) => typeof x === "string" && x.startsWith("https://"));
  if (icon) await rest("PATCH", `restaurant_brands?brand=eq.${encodeURIComponent(brand)}`, { logo: icon });
  const res = `browser: ${pages?.length ?? 0} pages, ${ok.length} with prices, ${banners} pictures read${aiBusy ? ", AI busy" : ""}, ${found.size} offers`;
  await rest("PATCH", `restaurant_brands?brand=eq.${encodeURIComponent(brand)}`, { last_result: res });
  return { brand, result: res };
}

// ───────── Offers restaurants publish on Google themselves (Google Shopping listings: their own title, price, picture and
// link). Searched a few times a day in Egypt; the free AI keeps only restaurant meal offers.
const SHOP_QUERIES = ["عروض المطاعم", "عرض وجبة", "عروض بيتزا", "عروض فراخ", "عروض برجر", "عروض مشويات", "عرض كشري", "عروض شاورما",
  "عروض سوشي", "عروض حلويات"];
export async function runShoppingOffers(rest: Rest, k = 4): Promise<Record<string, unknown>> {
  const key = Deno.env.get("SERPER_API_KEY");
  if (!key) return { error: "no search key" };
  // rotate through the queries: k per run
  const start = Math.floor(Date.now() / (6 * 3600_000)) * k % SHOP_QUERIES.length;
  const qs = Array.from({ length: k }, (_, i) => SHOP_QUERIES[(start + i) % SHOP_QUERIES.length]);
  const items: any[] = [];
  const dbg: string[] = [];
  for (const q of qs) {
    // Google Shopping (Egypt) + the product ads / popular products block of the normal search page
    const [shop, web] = await Promise.all(["shopping", "search"].map((ep) => fetch(`https://google.serper.dev/${ep}`, { method: "POST",
      signal: AbortSignal.timeout(10000), headers: { "X-API-KEY": key, "Content-Type": "application/json" },
      body: JSON.stringify({ q, gl: "eg", hl: "ar", location: "Cairo, Cairo Governorate, Egypt", num: 40 }) })
      .then(async (x) => x.ok ? x.json() : { _err: `${x.status} ${(await x.text()).slice(0, 80)}` }).catch((e) => ({ _err: String(e).slice(0, 60) }))));
    const fromWeb = [...(web?.shopping ?? []), ...(web?.ads ?? []).filter((a: any) => a?.price), ...(web?.products ?? [])];
    dbg.push(`${q}: shop ${shop?._err ?? (shop?.shopping?.length ?? 0)} [${Object.keys(shop ?? {}).join(",")}], web [${Object.keys(web ?? {}).join(",")}]`);
    for (const it of [...(shop?.shopping ?? []), ...fromWeb]) if (it?.title && it?.link && (it?.source || it?.seller)) items.push({ ...it, source: it.source ?? it.seller });
  }
  const uniq = [...new Map(items.map((i) => [String(i.link), i])).values()].slice(0, 80);
  if (!uniq.length) return { queries: qs, found: 0, dbg };
  const egp = (v: unknown) => { const n = Number(String(v ?? "").replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d))).replace(/[^\d.]/g, "")); return n > 0 ? n : NaN; };
  const g = await gemini("You sort Google Shopping results from Egypt. Keep ONLY restaurant/food-place meal offers (a meal, combo, pizza deal, " +
    "grill box, sandwich offer, dessert box from a restaurant, cafe or sweets shop). Drop groceries, supermarket products, frozen food, " +
    "kitchen tools and anything not a restaurant offer. For each kept item give the restaurant name (Arabic if known), the contents in short " +
    'Arabic, and old_price only if the title says it (e.g. "بدلا من 395"). Reply JSON {"keep":[{"n":number,"restaurant":"..","restaurant_ar":"..","items":"..","old_price":number|null}]}.',
    [{ role: "user", text: JSON.stringify(uniq.map((i, n) => ({ n, title: String(i.title).slice(0, 140), seller: i.source, price: i.price }))) }],
    { json: true, maxTokens: 3000, temperature: 0, timeoutMs: 55_000 });
  if (!g) return { queries: qs, found: uniq.length, error: "AI busy" };
  let keep: any[] = [];
  try { keep = JSON.parse(g.text).keep ?? []; } catch { return { error: "AI reply" }; }
  const rows: any[] = [], brands = new Map<string, any>();
  for (const k2 of keep) {
    const it = uniq[Number(k2.n)]; if (!it) continue;
    const price = egp(it.price); if (!(price > 0 && price < 20000)) continue;
    const brand = String(k2.restaurant || it.source).trim().slice(0, 60);
    let site: string | null = null;
    try { const u = new URL(String(it.link)); if (!/google\./.test(u.host)) site = u.origin; } catch { /* keep null */ }
    if (!brands.has(brand)) brands.set(brand, { brand, brand_ar: String(k2.restaurant_ar || brand).slice(0, 60), site,
      logo: site ? `https://www.google.com/s2/favicons?sz=128&domain=${new URL(site).host}` : null });
    const old = Number(k2.old_price);
    rows.push({ id: await idOf(`g|${it.link}`), brand, title: String(it.title).slice(0, 120), items: String(k2.items ?? "").slice(0, 300) || null,
      price, old_price: old > price ? old : null, image: typeof it.imageUrl === "string" && it.imageUrl.startsWith("http") ? it.imageUrl : null,
      url: String(it.link), seen_at: new Date().toISOString(), active: true, via: "google" });
  }
  if (brands.size) await rest("POST", "restaurant_brands", [...brands.values()], "return=minimal,resolution=ignore-duplicates");
  if (rows.length) await rest("POST", "restaurant_offers", rows, "return=minimal,resolution=merge-duplicates");
  // Google listings not seen for 3 days are gone
  await rest("PATCH", `restaurant_offers?via=eq.google&active=eq.true&seen_at=lt.${encodeURIComponent(new Date(Date.now() - 3 * 86400_000).toISOString())}`, { active: false });
  return { queries: qs, found: uniq.length, restaurant_offers: rows.length, dbg: dbg.slice(0, 3) };
}
