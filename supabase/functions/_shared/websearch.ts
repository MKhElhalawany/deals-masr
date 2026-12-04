// Prices of the same product anywhere on the web (Egyptian shops), free tiers only:
//  0) Serper (Google results incl. Google Shopping prices, 2,500 free), Tavily (1,000/month free), Brave (2,000/month free)
//     — whichever keys are set (SERPER_API_KEY / TAVILY_API_KEY / BRAVE_API_KEY), no card needed;
//  1) Gemini with Google Search grounding (free daily allowance) reads the live web results,
//  2) Google Programmable Search JSON API (100 free queries/day) when GOOGLE_CSE_KEY + GOOGLE_CSE_CX are set,
//     then each shop page is read (robots.txt respected) for its schema.org price.
import { gemini } from "./gemini.ts";
import { Robots } from "./robots.ts";

export let lastRaw = "";
export type WebOffer = { store: string; title: string; url: string; price: number; image_url: string | null };
const CSE_KEY = Deno.env.get("GOOGLE_CSE_KEY") ?? "", CSE_CX = Deno.env.get("GOOGLE_CSE_CX") ?? "";
const UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
const host = (u: string) => { try { return new URL(u).hostname.replace(/^www\./, ""); } catch { return ""; } };
/** Every EGP amount written in a text. */
const egpAll = (s: string): number[] => {
  const t = s.replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d))).replace(/,/g, "");
  const re = /(\d{2,7}(?:\.\d{1,2})?)\s*(?:EGP|LE|L\.E|ج\.?\s?م|جنيه)|(?:EGP|LE|ج\.?\s?م)\s*(\d{2,7}(?:\.\d{1,2})?)/gi;
  const out: number[] = []; let m;
  while ((m = re.exec(t))) out.push(Number(m[1] ?? m[2]));
  return out;
};
/** A snippet price only when it is the ONE price written there ("40 بدل 60", "وفر 20" are not trusted). */
const snippetPrice = (s: string) => {
  if (/(وفر|توفير|save|off|خصم|بدل|was|instead|قسط|installment|شهري|monthly)/i.test(s)) return NaN;
  const all = [...new Set(egpAll(s))];
  return all.length === 1 ? all[0] : NaN;
};
const egpNum = (s: string) => {
  const m = s.replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d))).replace(/,/g, "").match(/(\d{2,7}(?:\.\d{1,2})?)\s*(?:EGP|LE|L\.E|ج\.?\s?م|جنيه)|(?:EGP|LE|ج\.?\s?م)\s*(\d{2,7}(?:\.\d{1,2})?)/i);
  return m ? Number(m[1] ?? m[2]) : NaN;
};

async function viaGemini(product: string, price: number): Promise<WebOffer[]> {
  const g = await gemini(
    "You are a price researcher for Egypt. Use Google Search to find online shops in Egypt that sell EXACTLY this product " +
    "(same brand, model and size) right now, and their current price in EGP. Reply ONLY with a JSON array (max 8) of " +
    '{"store": shop name, "url": product page URL, "price": number in EGP, "title": product name on that page}. ' +
    "Only include prices you actually saw in the search results. If none, reply [].",
    [{ role: "user", text: `Product: ${product}\nCurrent price we know: ${price} EGP` }],
    { search: true, maxTokens: 1200, temperature: 0 });
  if (!g) return [];
  lastRaw = g.text.slice(0, 300) + " [" + g.model + "]";
  try {
    const arr = JSON.parse(g.text.slice(g.text.indexOf("["), g.text.lastIndexOf("]") + 1));
    const urls = (Array.isArray(arr) ? arr : []).map((o: any) => ({ store: String(o.store ?? host(String(o.url))).slice(0, 40), url: String(o.url ?? "") }))
      .filter((o) => o.url.startsWith("https://") && !/vertexaisearch|google\./.test(host(o.url))).slice(0, 8);
    // the AI only points at pages — the title, photo and price must come from the page itself (never from the AI or our own title)
    const out: WebOffer[] = [];
    await Promise.all(urls.map(async (o) => {
      const p = await Promise.race([pagePrice(o.url).catch(() => null), new Promise<null>((r) => setTimeout(() => r(null), 3500))]);
      if (p && p.title && p.price > 0) out.push({ store: o.store, title: p.title.slice(0, 200), url: o.url, price: p.price, image_url: p.image });
    }));
    return out;
  } catch { return []; }
}

const robotsCache = new Map<string, Robots>();
/** The shop page's own product data: price, title, photo and whether it is in stock (schema.org availability). */
export async function pagePrice(url: string): Promise<{ price: number; title: string; image: string | null; stock: boolean | null } | null> {
  const h = host(url); if (!h) return null;
  let rb = robotsCache.get(h);
  if (!rb) {
    const r = await fetch(`https://${new URL(url).host}/robots.txt`, { signal: AbortSignal.timeout(4000), headers: { "User-Agent": UA } }).catch(() => null);
    if (!r || (!r.ok && r.status >= 500)) return null;
    rb = new Robots(r.ok ? await r.text() : ""); robotsCache.set(h, rb);
  }
  if (!rb.ok(url)) return null;
  const r = await fetch(url, { signal: AbortSignal.timeout(6000), headers: { "User-Agent": UA, "Accept-Language": "ar-EG,en;q=0.8" } }).catch(() => null);
  if (!r?.ok) return null;
  const html = (await r.text()).slice(0, 1_500_000);
  const price = Number(html.match(/"price"\s*:\s*"?(\d+(?:\.\d+)?)"?[^{}]{0,200}"priceCurrency"\s*:\s*"EGP"/)?.[1]
    ?? html.match(/"priceCurrency"\s*:\s*"EGP"[^{}]{0,200}"price"\s*:\s*"?(\d+(?:\.\d+)?)/)?.[1]
    ?? html.match(/product:price:amount"\s+content="(\d+(?:\.\d+)?)"/)?.[1] ?? NaN);
  // a page lists one availability per size/colour: sold out only when NONE of them is in stock
  const avs = [...html.matchAll(/"availability"\s*:\s*"[^"]*?(InStock|OutOfStock|SoldOut|Discontinued|PreOrder|BackOrder|LimitedAvailability|InStoreOnly|OnlineOnly)"/gi)].map((m) => m[1].toLowerCase());
  const meta = html.match(/product:availability"\s+content="([^"]+)"/i)?.[1]?.toLowerCase();
  if (meta) avs.push(meta.replace(/\s/g, ""));
  const stock = !avs.length ? null : avs.some((a) => /^(instock|limitedavailability|instoreonly|onlineonly|preorder|backorder|available)$/.test(a)) ? true
    : avs.every((a) => /(outofstock|soldout|discontinued|oos)/.test(a)) ? false : null;
  if (!(price > 0) && stock === null) return null;
  return { price, stock, title: html.match(/<title>([^<]{3,200})<\/title>/)?.[1]?.trim() ?? "", image: html.match(/og:image"\s+content="([^"]+)"/)?.[1] ?? null };
}

async function viaCse(product: string): Promise<WebOffer[]> {
  if (!CSE_KEY || !CSE_CX) return [];
  const r = await fetch(`https://www.googleapis.com/customsearch/v1?key=${CSE_KEY}&cx=${CSE_CX}&gl=eg&num=10&q=${encodeURIComponent(product + " سعر")}`,
    { signal: AbortSignal.timeout(8000) }).catch(() => null);
  if (!r?.ok) return [];
  const items: any[] = (await r.json()).items ?? [];
  const out: WebOffer[] = [];
  await Promise.all(items.slice(0, 10).map(async (it) => {
    const url = String(it.link ?? ""); if (!url.startsWith("https://")) return;
    const pm = it.pagemap ?? {};
    let price = Number(pm.offer?.[0]?.price ?? pm.product?.[0]?.price ?? pm.metatags?.[0]?.["product:price:amount"] ?? NaN);
    if (!(price > 0)) price = egpNum(`${it.title ?? ""} ${it.snippet ?? ""}`);
    let title = String(it.title ?? ""), image = pm.cse_image?.[0]?.src ?? null;
    if (!(price > 0)) { const p = await pagePrice(url).catch(() => null); if (p && p.price > 0) { price = p.price; title = p.title || title; image = p.image ?? image; } }
    if (price > 0) out.push({ store: host(url), title, url, price, image_url: image });
  }));
  return out;
}

const SERPER = Deno.env.get("SERPER_API_KEY") ?? "", TAVILY = Deno.env.get("TAVILY_API_KEY") ?? "", BRAVE = Deno.env.get("BRAVE_API_KEY") ?? "";
type Hit = { title: string; url: string; text: string; price?: number; image?: string | null; source?: string; shop?: boolean };

async function serper(q: string): Promise<Hit[]> {
  if (!SERPER) return [];
  const hits: Hit[] = [];
  const call = (path: string, query: string, hl: string) => fetch(`https://google.serper.dev/${path}`, { method: "POST", signal: AbortSignal.timeout(8000),
    headers: { "X-API-KEY": SERPER, "Content-Type": "application/json" }, body: JSON.stringify({ q: query, gl: "eg", hl, num: 10 }) })   // 10 results = 1 search credit (11–100 cost 2)
    .then((r) => r.ok ? r.json() : null).catch(() => null);
  // Google Shopping has no Egypt results, so: Arabic + English Google searches limited to Egypt
  const en = q.replace(/سعر مصر$/, "").trim() + " price Egypt";
  const [web, web2] = await Promise.all([call("search", q, "ar"), call("search", en, "en")]);
  for (const w of web2?.organic ?? []) hits.push({ title: w.title, url: w.link, text: `${w.snippet ?? ""} ${w.price ?? ""}` });
  for (const w of web?.organic ?? []) hits.push({ title: w.title, url: w.link, text: `${w.snippet ?? ""} ${w.price ?? ""}` });
  lastRaw = `serper: ${web?.organic?.length ?? "x"} ar + ${web2?.organic?.length ?? "x"} en results`;
  return hits;
}
async function tavily(q: string): Promise<Hit[]> {
  if (!TAVILY) return [];
  const r = await fetch("https://api.tavily.com/search", { method: "POST", signal: AbortSignal.timeout(10000),
    headers: { Authorization: `Bearer ${TAVILY}`, "Content-Type": "application/json" },
    body: JSON.stringify({ query: q, country: "egypt", max_results: 10, search_depth: "basic" }) }).catch(() => null);
  if (!r?.ok) return [];
  return ((await r.json()).results ?? []).map((x: any) => ({ title: x.title, url: x.url, text: x.content ?? "" }));
}
async function brave(q: string): Promise<Hit[]> {
  if (!BRAVE) return [];
  const r = await fetch(`https://api.search.brave.com/res/v1/web/search?q=${encodeURIComponent(q)}&country=EG&count=15`,
    { signal: AbortSignal.timeout(8000), headers: { "X-Subscription-Token": BRAVE, Accept: "application/json" } }).catch(() => null);
  if (!r?.ok) return [];
  return ((await r.json()).web?.results ?? []).map((x: any) => ({ title: x.title, url: x.url, text: `${x.description ?? ""} ${(x.extra_snippets ?? []).join(" ")}` }));
}

/** Search engines → Egyptian shop offers with a price (from the result, or read from the shop page itself). */
async function viaSearch(product: string, ref = 0): Promise<WebOffer[]> {
  const q = `${product} سعر مصر`;
  const hits = (await Promise.all([serper(q), tavily(q), brave(q)])).flat().filter((h) => h.url?.startsWith("https://"));
  const egypt = (u: string) => /\.eg$|\.eg\//.test(host(u) + "/") || /(amazon\.eg|noon\.com|jumia\.com\.eg|btech|raneen|2b\.com\.eg|elarabygroup|cairosales|dubaiphone|carrefouregypt|hyperone|select-?ap|tradeline|elnekhely)/i.test(u);
  const out: WebOffer[] = [];
  const seen = new Set<string>();
  await Promise.all(hits.slice(0, 50).map(async (h) => {
    if (seen.has(h.url) || (!h.shop && /google\.|youtube|facebook|wikipedia|tiktok|instagram/.test(host(h.url)))) return;
    seen.add(h.url);
    // the price the shop's page itself publishes (structured product data) is the reliable one → try it first
    let price = NaN, title = h.title ?? "", image = h.image ?? null;   // a real title from the result/page, never our own
    if (egypt(h.url)) {
      const p = await Promise.race([pagePrice(h.url).catch(() => null), new Promise<null>((r) => setTimeout(() => r(null), 3500))]);
      if (p && p.price > 0) { price = p.price; title = p.title || title; image = p.image ?? image; }
    }
    if (!(price > 0)) price = h.price && h.price > 0 ? h.price : snippetPrice(`${h.title} ${h.text}`);
    // Google Shopping results for Egypt are priced in EGP; the shop's name comes with them
    if (ref > 0 && (price < ref * 0.35 || price > ref * 3)) return;   // an accessory, an instalment or another currency
    if (price > 0 && title.length >= 4 && (h.shop || egypt(h.url) || /EGP|ج\.?\s?م|جنيه/.test(h.text))) out.push({ store: (h.source || host(h.url)).slice(0, 40), title: title.slice(0, 200), url: h.url, price, image_url: image });
  }));
  return out;
}

const cache = new Map<string, { at: number; v: WebOffer[] }>();
/** Offers for the product from across the web (deduplicated by URL, cached 6 h to save the free quotas). */
export async function webOffers(product: string, price: number): Promise<WebOffer[]> {
  const key = product.toLowerCase().trim().slice(0, 120);
  const c = cache.get(key);
  if (c && Date.now() - c.at < 6 * 3600_000) return c.v;
  const lim = <T>(p: Promise<T[]>, ms: number) => Promise.race([p.catch(() => [] as T[]), new Promise<T[]>((r) => setTimeout(() => r([]), ms))]);
  const [a, b, d] = await Promise.all([lim(viaGemini(product, price), 6000), lim(viaCse(product), 6000), lim(viaSearch(product, price), 8500)]);
  const seen = new Set<string>();
  const v = [...d, ...a, ...b].filter((o) => !seen.has(o.url) && seen.add(o.url));
  cache.set(key, { at: Date.now(), v });
  return v;
}
/** Google Lens (via Serper): shops showing the same photo → Egyptian shop offers with the price read from their page. */
const lensCache = new Map<string, { at: number; v: WebOffer[] }>();
export async function lensOffers(image: string | null, ref = 0): Promise<WebOffer[]> {
  if (!SERPER || !image || !image.startsWith("https://")) return [];
  const c = lensCache.get(image);
  if (c && Date.now() - c.at < 12 * 3600_000) return c.v;
  const r = await fetch("https://google.serper.dev/lens", { method: "POST", signal: AbortSignal.timeout(8000),
    headers: { "X-API-KEY": SERPER, "Content-Type": "application/json" }, body: JSON.stringify({ url: image, gl: "eg", hl: "ar" }) })
    .then((x) => x.ok ? x.json() : null).catch(() => null);
  const items: any[] = [...(r?.organic ?? []), ...(r?.visual_matches ?? []), ...(r?.visualMatches ?? [])];
  const egypt = (u: string) => /\.eg$|\.eg\//.test(host(u) + "/") || /(amazon\.eg|noon\.com\/egypt|jumia\.com\.eg|btech|raneen|2b\.com\.eg|elarabygroup|cairosales|dubaiphone|carrefouregypt|hyperone)/i.test(u);
  const out: WebOffer[] = [];
  const seen = new Set<string>();
  await Promise.all(items.slice(0, 40).map(async (it) => {
    const url = String(it.link ?? it.url ?? "");
    if (!url.startsWith("https://") || seen.has(url) || !egypt(url)) return;
    seen.add(url);
    const p = await Promise.race([pagePrice(url).catch(() => null), new Promise<null>((res) => setTimeout(() => res(null), 3500))]);
    let price = p?.price ?? NaN;
    if (!(price > 0)) price = snippetPrice(`${it.title ?? ""} ${it.price ?? ""}`);
    if (!(price > 0) || (ref > 0 && (price < ref * 0.3 || price > ref * 3))) return;
    const title = (p?.title || String(it.title ?? "")).slice(0, 200);
    if (title.length < 4) return;
    out.push({ store: String(it.source ?? host(url)).slice(0, 40), title, url, price, image_url: p?.image ?? it.imageUrl ?? it.thumbnailUrl ?? null });
  }));
  lastRaw += ` · lens: ${items.length} → ${out.length}`;
  lensCache.set(image, { at: Date.now(), v: out });
  return out;
}

/** What Google Lens calls the thing in the picture (the most common words of the top matching results). */
export async function lensTitle(image: string): Promise<string | null> {
  if (!SERPER || !image.startsWith("https://")) return null;
  const r = await fetch("https://google.serper.dev/lens", { method: "POST", signal: AbortSignal.timeout(8000),
    headers: { "X-API-KEY": SERPER, "Content-Type": "application/json" }, body: JSON.stringify({ url: image, gl: "eg", hl: "en" }) })
    .then((x) => x.ok ? x.json() : null).catch(() => null);
  const titles: string[] = [...(r?.organic ?? []), ...(r?.visual_matches ?? []), ...(r?.visualMatches ?? [])]
    .map((it: any) => String(it.title ?? "")).filter((t) => t.length > 3).slice(0, 8);
  if (!titles.length) return null;
  // the first title, cut before the shop name / separators
  return titles[0].split(/\s[|–—-]\s|\s:\s/)[0].trim().slice(0, 80) || null;
}

export const webSearchConfigured = () => !!(SERPER || TAVILY || BRAVE || (CSE_KEY && CSE_CX));

/** SHEIN Saudi products for a query (Google results limited to shein.com, Saudi Arabia), with the riyal price when shown. */
export async function sheinOffers(q: string): Promise<{ title: string; url: string; sar: number | null; image: string | null }[]> {
  if (!SERPER || q.length < 2) return [];
  const r = await fetch("https://google.serper.dev/search", { method: "POST", signal: AbortSignal.timeout(7000),
    headers: { "X-API-KEY": SERPER, "Content-Type": "application/json" },
    body: JSON.stringify({ q: `${q} site:shein.com`, gl: "sa", hl: "ar", num: 10 }) }).then((x) => x.ok ? x.json() : null).catch(() => null);
  const out: { title: string; url: string; sar: number | null; image: string | null }[] = [];
  for (const o of r?.organic ?? []) {
    const url = String(o.link ?? "");
    if (!/shein\.com\/.*-p-\d{5,}/.test(url)) continue;
    const txt = `${o.title ?? ""} ${o.snippet ?? ""} ${o.price ?? ""}`;
    const m = txt.match(/(?:SR|SAR|ر\.?\s?س|﷼)\s*([\d.,]+)|([\d.,]+)\s*(?:SR|SAR|ر\.?\s?س|﷼)/i);
    const sar = m ? Number((m[1] ?? m[2]).replace(/,/g, "")) : null;
    out.push({ title: String(o.title ?? "").replace(/\s*\|\s*SHEIN.*$/i, "").slice(0, 160),
      url: url.replace(/\/\/(sa|www|eg|en)\.shein\.com/, "//ar.shein.com"), sar: sar && sar > 0 ? sar : null, image: o.imageUrl ?? null });
  }
  return out.slice(0, 6);
}
