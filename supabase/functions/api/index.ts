// App API (signed-in users only; Supabase verifies the JWT before this runs).
//   POST {action:"search", q, stores?, min_pct?, min_price?, max_price?, sort?, page?}
//   POST {action:"verify", deal_id}            → "يستاهل ولا لأ؟"
//   POST {action:"chat", messages:[{role,text}]} → shopping assistant (Gemini free tier, with our real deals)
import { gemini, geminiConfigured, type Turn } from "../_shared/gemini.ts";
import { dictTranslate, hasArabic, maxPriceOf, normalize, similarity, titleTokens, words } from "./text.ts";
import { Robots } from "../_shared/robots.ts";
import { audit } from "../_shared/audit.ts";
import { lensOffers, pagePrice, sheinOffers, webOffers } from "../_shared/websearch.ts";

const URL_ = Deno.env.get("SUPABASE_URL")!.replace(/\/$/, "");
const KEY = Deno.env.get("SERVICE_KEY") || Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const COLS = "id,store_id,title,url,image_url,category,audit_status,audit_note,typical_low,typical_high,brand,seller,original_price,current_price,discount_pct,deal_pct,min_discount_pct,best_price,rating,rating_count,active,deal_since,last_checked,updated_at";
const STORE_AR: Record<string, string> = { shein: "شي إن السعودية", amazon: "أمازون", noon: "نون", jumia: "جوميا", townteam: "تاون تيم", btech: "بي تك", raneen: "رنين",
  "2b": "2B", elaraby: "العربي", carrefour: "كارفور", dubaiphone: "دبي فون" };
/** store id or web host → a readable name ("www.btech.com" → "btech.com") */
const storeName = (s: string) => STORE_AR[s] ?? s.replace(/^www\./, "");
const CORS = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type" };

async function rest(method: string, path: string, body?: unknown, prefer = "return=representation"): Promise<any> {
  const r = await fetch(`${URL_}/rest/v1/${path}`, { method, body: body === undefined ? undefined : JSON.stringify(body),
    headers: { apikey: KEY, Authorization: `Bearer ${KEY}`, "Content-Type": "application/json", Prefer: prefer } });
  if (!r.ok) throw new Error(`${method} ${path.split("?")[0]} → ${r.status}: ${(await r.text()).slice(0, 200)}`);
  const t = await r.text();
  return t ? JSON.parse(t) : null;
}
const enc = encodeURIComponent;
const ilikeWord = (w: string) => `title.ilike.*${w.replace(/[(),*]/g, " ").trim()}*`;

function userId(req: Request): string | null {
  try {
    const tok = (req.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "");
    const p = JSON.parse(atob(tok.split(".")[1].replace(/-/g, "+").replace(/_/g, "/")));
    return p.role === "authenticated" ? p.sub : null;
  } catch { return null; }
}

// ───────── query translation (dictionary → cache → Gemini)
async function englishOf(q: string): Promise<string | null> {
  const n = normalize(q);
  if (!hasArabic(n)) return null;
  const d = dictTranslate(n);
  if (d) return d;
  const hit = (await rest("GET", `query_translations?select=en&q=eq.${enc(n)}`))[0];
  if (hit) return hit.en || null;
  const g = await gemini("You translate Egyptian Arabic shopping searches into the short English product search a shopper would type on Amazon. Reply with JSON {\"en\": \"...\"} only. Keep brand names and model numbers.",
    [{ role: "user", text: q }], { json: true, maxTokens: 60, temperature: 0 });
  let en = "";
  try { en = String(JSON.parse(g?.text ?? "{}").en ?? "").toLowerCase().slice(0, 120); } catch { /* ignore */ }
  if (en) await rest("POST", "query_translations", [{ q: n, en }], "return=minimal,resolution=merge-duplicates").catch(() => {});
  return en || null;
}

// ───────── search
async function search(b: any, uid: string) {
  const q = String(b.q ?? "").trim().slice(0, 100);
  const en = q ? await englishOf(q) : null;
  const variants = [q, en].filter((v): v is string => !!v).map(words).filter((w) => w.length);
  const f: string[] = ["select=" + COLS, "active=eq.true"];
  if (variants.length) f.push(`or=(${variants.map((ws) => `and(${ws.map(ilikeWord).join(",")})`).join(",")})`);
  const stores = (b.stores ?? []).filter((s: string) => /^[a-z]+$/.test(s));
  if (stores.length) f.push(`store_id=in.(${stores.join(",")})`);
  if (Number(b.min_pct) > 0) f.push(`deal_pct=gte.${Number(b.min_pct)}`);
  if (Number(b.min_price) > 0) f.push(`current_price=gte.${Number(b.min_price)}`);
  if (Number(b.max_price) > 0) f.push(`current_price=lte.${Number(b.max_price)}`);
  const order = { price_asc: "current_price.asc", price_desc: "current_price.desc", newest: "deal_since.desc" }[String(b.sort)] ?? "deal_pct.desc.nullslast";
  const page = Math.max(1, Number(b.page) || 1), size = 30;
  f.push(`order=${order}`, `limit=${size + 1}`, `offset=${(page - 1) * size}`);
  const rows = await rest("GET", `deals?${f.join("&")}`);
  // live search in the stores (server side) for new queries; results arrive in the DB within seconds
  let live = false;
  if (!b.no_live && q.length >= 2 && page === 1 && rows.length < 10) {
    const lq = en || q;
    await rest("POST", "search_requests", [{ user_id: uid, query: lq.slice(0, 80), ...(stores.length ? { stores } : {}) }], "return=minimal")
      .then(() => { live = true; }).catch(() => {});
  }
  return { items: rows.slice(0, size), has_more: rows.length > size, english: en, live };
}

// ───────── "يستاهل ولا لأ؟"
/** live offers from the scan function (robots-checked store search), empty on any problem */
async function liveOffers(q: string): Promise<{ store: string; title: string; url: string; price: number; image_url: string | null }[]> {
  const secret = Deno.env.get("CRON_SECRET");
  if (!secret || q.length < 3) return [];
  try {
    const r = await fetch(`${URL_}/functions/v1/scan`, { method: "POST", signal: AbortSignal.timeout(12_000),
      headers: { "Content-Type": "application/json", "x-cron-secret": secret }, body: JSON.stringify({ job: "compare", q }) });
    return r.ok ? ((await r.json()).offers ?? []).filter((o: any) => Number(o.price) > 0) : [];
  } catch { return []; }
}

/** which candidates are the SAME product (model/size/pack) — AI when available, else strict title similarity */
/** Wait at most [ms] for [p]; then use [fallback] (keeps "يستاهل ولا لأ" fast when the free AI is slow). */
const within = <T>(p: Promise<T>, ms: number, fallback: T): Promise<T> =>
  Promise.race([p.catch(() => fallback), new Promise<T>((r) => setTimeout(() => r(fallback), ms))]);

/** Model codes in a title ("KB2089", "HD9252/91", "AFS-330") — not sizes / powers like 1800W, 5.5L, 128GB. */
function modelCodes(t: string): string[] {
  return [...new Set((t.match(/[a-z0-9][a-z0-9\-\/]{1,}[a-z0-9]/gi) ?? [])
    .map((x) => x.toLowerCase().replace(/[-\/]/g, ""))
    .filter((x) => /\d/.test(x) && /[a-z]/.test(x) && x.length >= 3 &&
      !/^\d+(\.\d+)?(gb|tb|mb|w|kw|l|ml|mah|hz|inch|in|cm|mm|kg|g|v|pcs|pc|x|k|m|mp|ghz)$/.test(x) && !/^(19|20)\d\d$/.test(x)))];
}
/** Same model? When the deal has a model code, the other title must carry it (exact model, not "something close"). */
function sameModel(codes: string[], title: string): boolean {
  if (!codes.length) return true;
  const t = title.toLowerCase().replace(/[-\/\s]/g, "");
  return codes.some((c) => t.includes(c));
}

// ───────── exact-product identity: brand + the product's own name + size must all agree, then the photos are compared
const GENERIC = new Set(("perfume parfum eau de toilette edp edt cologne spray mist body for women men woman man ladies girls boys kids unisex " +
  "the and with of in new original genuine authentic set pack piece pcs pc size color colour black white red blue pink gold silver " +
  "smart phone mobile shoes shirt tshirt dress bag cream lotion oil gel shampoo serum mask watch for-women for-men " +
  "عطر برفان بارفان للنساء للرجال نسائي رجالي حريمي للجنسين اصلي أصلي جديد مقاس لون اسود ابيض احمر ازرق " +
  "price egypt سعر مصر buy online offer best").split(" "));
const norm = (t: string) => t.toLowerCase().replace(/[أإآ]/g, "ا").replace(/ة/g, "ه").replace(/[^a-z0-9\u0600-\u06FF]+/g, " ").trim();
/** sizes written in a title: 100ml, 50 ml, 128gb, 1.5l, 2kg … normalised */
function sizesOf(t: string): string[] {
  return [...new Set([...t.toLowerCase().replace(/,/g, ".").matchAll(/(\d+(?:\.\d+)?)\s*(ml|مل|l|لتر|gb|tb|kg|g|جم|كجم|w|mah|inch|بوصه|pcs|قطعه)\b/g)]
    .map((m) => `${Number(m[1])}${({ "مل": "ml", "لتر": "l", "جم": "g", "كجم": "kg", "بوصه": "inch", "قطعه": "pcs" } as any)[m[2]] ?? m[2]}`))];
}
type Identity = { brand: string[]; name: string[]; sizes: string[]; codes: string[] };
function identityOf(title: string, brand: string | null): Identity {
  const b = norm(brand ?? "").split(" ").filter((w) => w.length >= 2 && !GENERIC.has(w));
  const name = [...new Set(norm(title).split(" ").filter((w) => w.length >= 3 && !GENERIC.has(w) && !b.includes(w) &&
    !/^\d+(\.\d+)?(ml|l|gb|tb|kg|g|w|mah)?$/.test(w)))].slice(0, 6);
  return { brand: b, name, sizes: sizesOf(title), codes: modelCodes(title) };
}
/** true only when the other title is the SAME product: its brand, its model code, most of its own name, and the same size */
function sameIdentity(id: Identity, other: string): boolean {
  const t = norm(other), tc = t.replace(/\s/g, "");
  // only judge words written in a script the other title uses (an English title can't contain the Arabic name)
  const ar = /[\u0600-\u06FF]/.test(t), la = /[a-z]/.test(t);
  const usable = (w: string) => (/[\u0600-\u06FF]/.test(w) ? ar : la);
  const brand = id.brand.filter(usable), name = id.name.filter(usable);
  if (brand.length && !brand.every((w) => t.includes(w))) return false;
  if (id.codes.length && !id.codes.some((c) => tc.includes(c))) return false;
  if (!brand.length && !name.length && !id.codes.length) return false;   // nothing to prove it's the same thing
  if (name.length) {
    const hit = name.filter((w) => t.includes(w)).length;
    if (hit < Math.max(1, Math.ceil(name.length * (id.codes.length ? 0.34 : 0.6)))) return false;
  }
  const os = sizesOf(other);
  if (id.sizes.length && os.length && !id.sizes.some((x) => os.includes(x))) return false;
  return true;
}
/** price-comparison sites list "from" prices of many sellers/sizes — never the same offer */
const AGGREGATOR = /(pricena|yaoota|ikhtiar|priceintel|pricearabia|getprice|kanbkam|tsawq|compare|pricespy|pricee)/i;

const b64Of = async (url: string | null): Promise<{ mime: string; data: string } | null> => {
  if (!url || !url.startsWith("https://")) return null;
  const r = await fetch(url, { signal: AbortSignal.timeout(3000) }).catch(() => null);
  if (!r?.ok) return null;
  const mime = (r.headers.get("content-type") ?? "image/jpeg").split(";")[0];
  if (!/^image\/(jpeg|png|webp)$/.test(mime)) return null;
  const buf = new Uint8Array(await r.arrayBuffer());
  if (buf.length < 500 || buf.length > 900_000) return null;
  let bin = ""; for (let i = 0; i < buf.length; i += 0x8000) bin += String.fromCharCode(...buf.subarray(i, i + 0x8000));
  return { mime, data: btoa(bin) };
};
type PhotoClass = "same" | "color" | "similar" | "different";
/** AI looks at the deal's photo and each candidate's photo: same item / same model other colour / similar item / unrelated.
 *  Candidates it couldn't look at are missing from the map. */
async function photoClass<T extends { image_url: string | null }>(img: string | null, pool: T[]): Promise<Map<T, PhotoClass>> {
  const out = new Map<T, PhotoClass>();
  const withImg = pool.filter((p) => p.image_url).slice(0, 8);
  if (!img || !withImg.length) return out;
  const [target, ...imgs] = await Promise.all([b64Of(img), ...withImg.map((p) => b64Of(p.image_url))]);
  if (!target) return out;
  const turns: Turn[] = [{ role: "user", text: "TARGET product photo:", image: target }];
  const idx: number[] = [];
  imgs.forEach((im, i) => { if (im) { idx.push(i); turns.push({ role: "user", text: `Candidate ${idx.length - 1}:`, image: im }); } });
  if (!idx.length) return out;
  turns.push({ role: "user", text: "Classify every candidate against the target. same = the very same product (same brand, same model/design/label). " +
    "color = same model but another colour/colourway. similar = a different model or brand of the same kind of product that a shopper " +
    "could buy instead. different = another kind of product, an accessory, or unrelated. " +
    'Reply JSON {"same":[numbers],"color":[numbers],"similar":[numbers],"different":[numbers]}.' });
  const g = await gemini("You compare product photos for an Egyptian price-comparison app. Be strict about 'same': a different logo, " +
    "label, bottle/packaging design, sole or shape means it is NOT the same model.", turns, { json: true, maxTokens: 120, temperature: 0 });
  if (!g) return out;
  try {
    const o = JSON.parse(g.text);
    for (const cls of ["different", "similar", "color", "same"] as PhotoClass[])   // later wins: "same" beats a double listing
      for (const k of (o[cls] ?? []).map(Number)) if (idx[k] !== undefined) out.set(withImg[idx[k]], cls);
  } catch { /* no verdict */ }
  return out;
}

/** AI reads the titles: which candidates are the SAME product, which are only SIMILAR (an alternative a shopper would consider). */
async function classifyTitles<T extends { title: string; price: number; store: string }>(title: string, brand: string | null, price: number, pool: T[]):
    Promise<{ same: T[]; similar: T[] } | null> {
  if (!pool.length) return { same: [], similar: [] };
  const g = await gemini("You match products for an Egyptian price-comparison app. For the target and numbered candidates decide: " +
    "same = exactly the same product (same brand, model, size/capacity, pack count; colour may differ; titles may be worded " +
    "differently or in Arabic/English — judge the model, not the wording). similar = not the same model but the same kind of product " +
    "a shopper would compare (another model/brand/size of it). Leave out accessories, spare parts, bundles and unrelated items. " +
    'Reply JSON {"same":[numbers],"similar":[numbers]}.',
    [{ role: "user", text: JSON.stringify({ target: { title: title.slice(0, 200), brand, price },
      candidates: pool.map((p, i) => ({ n: i, title: p.title.slice(0, 160), store: p.store, price: p.price })) }) }],
    { json: true, maxTokens: 300, temperature: 0 });
  if (!g) return null;
  try {
    const o = JSON.parse(g.text);
    const same = [...new Set<number>((o.same ?? []).map(Number))].filter((i) => pool[i]).map((i) => pool[i]);
    const similar = [...new Set<number>((o.similar ?? []).map(Number))].filter((i) => pool[i] && !same.includes(pool[i])).map((i) => pool[i]);
    return { same, similar };
  } catch { return null; }
}

async function sameProduct<T extends { title: string; price: number }>(title: string, price: number, pool: T[]): Promise<T[]> {
  if (!pool.length) return [];
  const g = await gemini("You match products. Given a target product and numbered candidates, return a JSON array of the numbers " +
    "of candidates that are the SAME product (same brand, model, size/capacity and pack count; color may differ). Reply [] if none.",
    [{ role: "user", text: JSON.stringify({ target: { title: title.slice(0, 200), price }, candidates: pool.map((p, i) => ({ n: i, title: p.title.slice(0, 160), price: p.price })) }) }],
    { json: true, maxTokens: 200, temperature: 0 });
  if (g) {
    try {
      const ids = JSON.parse(g.text);
      if (Array.isArray(ids)) return ids.map(Number).filter((i) => pool[i]).map((i) => pool[i])
        .filter((p) => p.price > price * 0.3 && p.price < price * 3);   // guard against accessories / bundles
    } catch { /* fall through */ }
  }
  return pool.filter((p) => similarity(p.title, title) >= 0.6 && p.price > price * 0.4 && p.price < price * 2.5);
}

/** Customer's 50% deposit screenshot → private storage, then the owner is notified (WhatsApp) by the scan function. */
async function orderDeposit(b: any, uid: string) {
  const id = String(b.order_id ?? "");
  const data = String(b.image ?? "");
  if (!/^[A-Z0-9]{6,20}$/.test(id)) return { error: "طلب غير صحيح" };
  if (data.length < 100 || data.length > 3_000_000 || !/^[A-Za-z0-9+/=]+$/.test(data)) return { error: "صورة التحويل مش واضحة" };
  const o = (await rest("GET", `orders?select=id,user_id,total_egp,status&id=eq.${id}`))[0];
  if (!o || o.user_id !== uid) return { error: "الطلب مش موجود" };
  const bytes = Uint8Array.from(atob(data), (ch) => ch.charCodeAt(0));
  const up = await fetch(`${URL_}/storage/v1/object/deposits/${id}.jpg`, { method: "POST",
    headers: { apikey: KEY, Authorization: `Bearer ${KEY}`, "Content-Type": "image/jpeg", "x-upsert": "true" }, body: bytes });
  if (!up.ok) return { error: "مقدرناش نرفع الصورة، جرب تاني", detail: (await up.text()).slice(0, 120) };
  await rest("PATCH", `orders?id=eq.${id}`, { deposit_path: `deposits/${id}.jpg`, deposit_egp: Math.round(Number(o.total_egp) / 2) }, "return=minimal");
  const secret = Deno.env.get("CRON_SECRET");
  if (secret) await fetch(`${URL_}/functions/v1/scan`, { method: "POST", signal: AbortSignal.timeout(20_000),
    headers: { "Content-Type": "application/json", "x-cron-secret": secret }, body: JSON.stringify({ job: "order", id }) }).catch(() => null);
  return { ok: true };
}

/** Photo → the words SHEIN's search understands (free AI vision), so a photo search works inside the app. */
async function imageQuery(b: any) {
  const data = String(b.image ?? "");
  if (data.length < 100 || data.length > 1_500_000 || !/^[A-Za-z0-9+/=]+$/.test(data)) return { error: "الصورة مش واضحة" };
  const g = await gemini("You turn a product photo into a short shopping search query for SHEIN (English, 3-7 words: " +
    "colour + material/pattern + product type + key details, e.g. 'burgundy chiffon long sleeve maxi dress'). " +
    'Reply JSON {"query": string, "arabic": short Arabic name of the product}.',
    [{ role: "user", text: "Product photo:", image: { mime: b.mime === "image/png" ? "image/png" : "image/jpeg", data } }],
    { json: true, maxTokens: 120, temperature: 0 });
  if (!g) return { error: "البحث بالصورة مشغول دلوقتي، جرب كمان شوية" };
  try { const o = JSON.parse(g.text); if (o?.query) return { query: String(o.query).slice(0, 80), arabic: String(o.arabic ?? "").slice(0, 60) }; } catch { /* below */ }
  return { error: "معرفناش نحدد المنتج من الصورة، جرب صورة أوضح" };
}

// ───────── smart search words: "جاكيت" also finds "jacket", "coat", "جاكت"… (AI, cached)
const expandCache = new Map<string, string[][]>();
async function expand(b: any) {
  const q = String(b.q ?? "").trim().toLowerCase().slice(0, 60);
  if (q.length < 2) return { groups: [] };
  if (expandCache.has(q)) return { groups: expandCache.get(q) };
  const g = await gemini("Egyptian shopping search. Split the query into its product concepts (ignore filler words like عايز/ابحث/لو سمحت) " +
    "and, for each, list the words a product TITLE on Amazon.eg / Noon / Jumia might use: English synonyms and singular/plural, " +
    "Arabic spellings (Egyptian and standard), common brand-free variants. Reply JSON " +
    '{"groups": [["jacket","coat","جاكيت","جاكت","جواكت"], ...]} — at most 3 groups, at most 8 lowercase words each.',
    [{ role: "user", text: q }], { json: true, maxTokens: 220, temperature: 0 });
  let groups: string[][] = [];
  try {
    const o = JSON.parse(g?.text ?? "{}");
    groups = (Array.isArray(o.groups) ? o.groups : []).slice(0, 3).map((x: unknown) => (Array.isArray(x) ? x : [])
      .map((w) => String(w).toLowerCase().replace(/[(),*%\\]/g, "").trim()).filter((w) => w.length >= 2 && w.length <= 30).slice(0, 8))
      .filter((x: string[]) => x.length);
  } catch { /* no AI right now → the app uses its own word list */ }
  if (groups.length) { if (expandCache.size > 500) expandCache.clear(); expandCache.set(q, groups); }
  return { groups };
}

// ───────── restaurants: hotline + menu / offers pages for a chain (Google Egypt via Serper, cached 24 h; links only, no scraping)
const restInfoCache = new Map<string, { at: number; v: unknown }>();
async function restaurantInfo(b: any) {
  const name = String(b.name ?? "").trim().slice(0, 60);
  if (name.length < 2) return { error: "اسم المطعم ناقص" };
  const c = restInfoCache.get(name);
  if (c && Date.now() - c.at < 24 * 3600_000) return c.v;
  const key = Deno.env.get("SERPER_API_KEY");
  if (!key) return { hotline: null, links: [] };
  const call = (q: string) => fetch("https://google.serper.dev/search", { method: "POST", signal: AbortSignal.timeout(7000),
    headers: { "X-API-KEY": key, "Content-Type": "application/json" }, body: JSON.stringify({ q, gl: "eg", hl: "ar", num: 10 }) })
    .then((x) => x.ok ? x.json() : null).catch(() => null);
  const [menu, offers] = await Promise.all([call(`${name} منيو أسعار رقم الخط الساخن`), call(`عروض ${name} اليوم`)]);
  const items: any[] = [...(menu?.organic ?? []), ...(offers?.organic ?? [])];
  // the restaurant's current offers as Google Egypt shows them (newest pages first when dated)
  const offerLinks = (offers?.organic ?? []).filter((o: any) => typeof o.link === "string" && o.link.startsWith("https://") &&
      /عرض|عروض|خصم|offer|deal|promo|%/i.test(`${o.title ?? ""} ${o.snippet ?? ""}`))
    .slice(0, 8).map((o: any) => ({ title: String(o.title ?? "").slice(0, 90), url: o.link, snippet: String(o.snippet ?? "").slice(0, 200), date: o.date ?? null }));
  const kg = menu?.knowledgeGraph ?? {};
  const text = items.map((o) => `${o.title ?? ""} ${o.snippet ?? ""}`).join(" ") + " " + JSON.stringify(kg);
  const hotline = (text.replace(/[٠-٩]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d))).match(/(?<!\d)(1[5-9]\d{3})(?!\d)/) ?? [])[1] ?? null;
  const seen = new Set<string>();
  const links = (menu?.organic ?? []).filter((o: any) => typeof o.link === "string" && o.link.startsWith("https://") && !seen.has(o.link) && seen.add(o.link) &&
      !/facebook\.com\/(sharer|login)|youtube|tiktok/.test(o.link))
    .slice(0, 10).map((o: any) => ({ title: String(o.title ?? "").slice(0, 90), url: o.link, snippet: String(o.snippet ?? "").slice(0, 160) }));
  const logo = typeof kg.imageUrl === "string" && kg.imageUrl.startsWith("https://") ? kg.imageUrl : null;
  if (logo) await rest("PATCH", `restaurants?chain_name=eq.${enc(name)}&logo=is.null`, { logo }, "return=minimal").catch(() => {});
  const v = { hotline, links, offers: offerLinks, logo, phone: kg.phone ?? null, address: kg.address ?? null, rating: kg.rating ?? null };
  if (restInfoCache.size > 1000) restInfoCache.clear();
  restInfoCache.set(name, { at: Date.now(), v });
  return v;
}

// ───────── restaurant menu: Google Egypt → pages that robots.txt allows us to read → the AI lists the dishes and prices.
// Cached a week per chain. Prices are what that page shows (may be old) — the app always shows the source and date.
const UA_MENU = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
const robotsMenu = new Map<string, Robots>();
async function readAllowed(url: string): Promise<string | null> {
  let u: URL; try { u = new URL(url); } catch { return null; }
  let rb = robotsMenu.get(u.host);
  if (!rb) {
    const r = await fetch(`${u.origin}/robots.txt`, { signal: AbortSignal.timeout(4000), headers: { "User-Agent": UA_MENU } }).catch(() => null);
    if (!r || (!r.ok && r.status >= 500)) return null;
    rb = new Robots(r.ok ? await r.text() : ""); robotsMenu.set(u.host, rb);
  }
  if (!rb.ok(url)) return null;
  const r = await fetch(url, { signal: AbortSignal.timeout(7000), headers: { "User-Agent": UA_MENU, "Accept-Language": "ar-EG,ar;q=0.9,en;q=0.8" } }).catch(() => null);
  if (!r?.ok || !/html/i.test(r.headers.get("content-type") ?? "")) return null;
  const html = (await r.text()).slice(0, 2_000_000);
  const text = html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>|<noscript[\s\S]*?<\/noscript>/gi, " ")
    .replace(/<(br|\/p|\/li|\/tr|\/h\d|\/div)[^>]*>/gi, "\n").replace(/<[^>]+>/g, " ")
    .replace(/&nbsp;/g, " ").replace(/&amp;/g, "&").replace(/[ \t]+/g, " ").replace(/\n\s*\n+/g, "\n").trim();
  return text.length > 300 ? text.slice(0, 24_000) : null;
}
async function restaurantMenu(b: any) {
  const name = String(b.name ?? "").trim().slice(0, 60);
  if (name.length < 2) return { error: "اسم المطعم ناقص" };
  const cached = (await rest("GET", `restaurant_menus?select=items,source_url,source_title,fetched_at&name=eq.${enc(name)}`).catch(() => []))[0];
  if (cached && Date.now() - Date.parse(cached.fetched_at) < 7 * 86400_000)
    return { items: cached.items, source: cached.source_url, source_title: cached.source_title, at: cached.fetched_at };
  const key = Deno.env.get("SERPER_API_KEY");
  if (!key) return { items: [] };
  const s = await fetch("https://google.serper.dev/search", { method: "POST", signal: AbortSignal.timeout(7000),
    headers: { "X-API-KEY": key, "Content-Type": "application/json" },
    body: JSON.stringify({ q: `منيو ${name} بالأسعار`, gl: "eg", hl: "ar", num: 10 }) }).then((x) => x.ok ? x.json() : null).catch(() => null);
  const links: { link: string; title: string }[] = (s?.organic ?? []).filter((o: any) => typeof o.link === "string" && o.link.startsWith("https://") &&
    !/facebook|instagram|tiktok|youtube|twitter|x\.com/.test(o.link)).slice(0, 5);
  // read the candidate pages in parallel (only where robots.txt allows), keep the 2 with most prices in them
  const pages = (await Promise.all(links.map(async (l) => ({ ...l, text: await within(readAllowed(l.link), 9000, null) }))))
    .filter((p) => p.text).map((p) => ({ ...p, prices: (p.text!.match(/\d{2,4}(?:\.\d{1,2})?\s*(?:ج|جنيه|EGP|LE|L\.E)/gi) ?? []).length }))
    .sort((a, b) => b.prices - a.prices).slice(0, 2);
  let best: { items: any[]; url: string; title: string } | null = null;
  for (const p of pages) {
    if (p.prices < 5) continue;
    const g = await within(gemini("You extract a restaurant menu from a web page's text. Only items of the restaurant named by the user " +
      "(ignore other restaurants, ads, comments). Reply JSON {\"items\":[{\"section\":\"section name in Arabic\",\"name\":\"dish\"," +
      "\"price\":number in EGP,\"note\":\"size/details or empty\"}]} — at most 120 items, prices exactly as written on the page; " +
      "never invent a price. If the page has no menu with prices for this restaurant reply {\"items\":[]}.",
      [{ role: "user", text: `Restaurant: ${name}\nPage: ${p.title}\n\n${p.text}` }], { json: true, maxTokens: 6000, temperature: 0 }), 25000, null);
    if (!g) continue;
    try {
      const items = (JSON.parse(g.text).items ?? []).filter((i: any) => i && typeof i.name === "string" && Number(i.price) > 0 && Number(i.price) < 100000)
        .slice(0, 120).map((i: any) => ({ section: String(i.section ?? "").slice(0, 40), name: String(i.name).slice(0, 80),
          price: Number(i.price), note: String(i.note ?? "").slice(0, 60) }));
      if (items.length >= 5 && (!best || items.length > best.items.length)) best = { items, url: p.link, title: p.title };
      if (best && best.items.length >= 25) break;
    } catch { /* next page */ }
  }
  const row = { name, items: best?.items ?? [], source_url: best?.url ?? null, source_title: best?.title?.slice(0, 120) ?? null, fetched_at: new Date().toISOString() };
  if (best) await rest("POST", "restaurant_menus", [row], "return=minimal,resolution=merge-duplicates").catch(() => {});
  return { items: row.items, source: row.source_url, source_title: row.source_title, at: row.fetched_at };
}

async function verify(dealId: string) {
  const d = (await rest("GET", `deals?select=${COLS}&id=eq.${enc(dealId)}`))[0];
  if (!d) return { error: "العرض ده مبقاش موجود" };
  const price = Number(d.current_price);
  const cached = (await rest("GET", `deal_verdicts?select=result,created_at&deal_id=eq.${enc(dealId)}&price=eq.${price}`))[0];
  if (cached && cached.result?.v === 7 && cached.result?.code !== "insufficient" && Array.isArray(cached.result?.offers) && Array.isArray(cached.result?.web) &&
      (cached.result.offers.length > 1 || cached.result.web.length > 0) && Date.now() - Date.parse(cached.created_at) < 12 * 3600_000) return cached.result;

  const hist: { current_price: string; original_price: string | null; checked_at: string }[] =
    await rest("GET", `price_history?select=current_price,original_price,checked_at&deal_id=eq.${enc(dealId)}&order=checked_at.asc&limit=500`);
  const prices = hist.map((h) => Number(h.current_price));
  const firstSeen = hist[0]?.checked_at ?? d.deal_since;
  const days = Math.max(0, (Date.now() - Date.parse(firstSeen)) / 86400_000);
  const lowest = prices.length ? Math.min(...prices, price) : price;
  const highest = prices.length ? Math.max(...prices, price) : price;
  const orig = d.original_price ? Number(d.original_price) : null;
  const origEverCharged = orig ? prices.some((p) => p >= orig * 0.97) : false;

  // 1) candidates: our whole database (every store, active or recent) + live store search (robots-allowed)
  const toks = titleTokens(d.title).slice(0, 3);
  type Cand = { id?: string; store: string; title: string; url: string; price: number; image_url: string | null;
    active?: boolean; checked?: string; stock?: boolean | null; note?: string | null; lens?: boolean };
  let pool: Cand[] = [];
  if (toks.length >= 1) {
    const rows = await rest("GET", `deals?select=id,store_id,title,url,current_price,image_url,last_checked,active&id=neq.${enc(dealId)}&last_checked=gt.${enc(new Date(Date.now() - 2 * 86400_000).toISOString())}&and=(${toks.slice(0, 2).map(ilikeWord).join(",")})&order=current_price.asc&limit=25`).catch(() => []);
    pool = rows.map((o: any) => ({ id: o.id, store: o.store_id, title: o.title, url: o.url, price: Number(o.current_price), image_url: o.image_url,
      active: o.active !== false, checked: o.last_checked }));
  }
  const auditP = (!d.typical_high && d.audit_status !== "fake")
    ? within(audit([{ id: d.id, title: d.title, store: d.store_id, current_price: price, original_price: d.original_price ? Number(d.original_price) : null }]), 7000, null as any)
    : Promise.resolve(null);
  // search by brand + name + the exact model code (so Google returns this model, not similar ones)
  const codes = modelCodes(d.title);
  const ident = identityOf(d.title, d.brand);
  // full name: brand + the product's own name + size + model, so Google returns THIS product
  const q = [...new Set([...ident.brand, ...ident.name.slice(0, 4), ...ident.sizes.slice(0, 1), ...codes.slice(0, 2)])].join(" ") ||
    words(d.title).slice(0, 5).join(" ");
  // name search (Google Egypt) + photo search (Google Lens: the same picture on other Egyptian shops) + live store search
  const [live, web, lens] = await Promise.all([liveOffers(words(d.title).slice(0, 6).join(" ")), webOffers(q, price),
    within(lensOffers(d.image_url, price), 9000, [])]);
  for (const o of web) if (!pool.some((p) => p.url === o.url) && o.url !== d.url) pool.push(o);
  for (const o of lens) if (!pool.some((p) => p.url === o.url) && o.url !== d.url) pool.push({ ...o, lens: true });
  for (const o of live) if (!pool.some((p) => p.url === o.url) && o.url !== d.url) pool.push(o);
  // 1b) believable candidates only: a real title, a believable price, no price-comparison listing pages
  pool = pool.filter((p) => p.title && p.title.length >= 4 && !AGGREGATOR.test(p.url) && p.price > price * 0.3 && p.price < price * 3);
  const strongText = (p: { title: string }) => sameIdentity(ident, p.title) && sameModel(codes, p.title) && (ident.brand.length > 0 || codes.length > 0);
  // 1c) the AI reads the titles: same product / similar product (any wording, Arabic or English)
  const byText = await within(classifyTitles(d.title, d.brand, price, pool.slice(0, 40)), 7000, null) ?? {
    same: pool.filter(strongText),
    similar: pool.filter((p) => !strongText(p) && (p.lens || similarity(p.title, d.title) >= 0.45)) };
  // 1d) the AI compares the photos and has the last word
  const looked = [...byText.same, ...byText.similar.sort((x, y) => x.price - y.price)].slice(0, 8);
  const ph = await within(photoClass(d.image_url, looked), 9000, new Map<Cand, PhotoClass>());
  let matches: Cand[] = [], alike: Cand[] = [];
  for (const p of byText.same) {
    const v = ph.get(p);
    if (v === "different") continue;
    if (v === "same" || v === "color" || (v === undefined && strongText(p))) matches.push({ ...p, note: v === "color" ? "لون/شكل تاني من نفس الموديل" : null });
    else alike.push(p);   // the title says same but the photo (or lack of proof) says only similar
  }
  for (const p of byText.similar) { const v = ph.get(p); if (v !== "different") (v === "same" ? matches : alike).push(p); }
  // 1e) right now: re-read each shop page for TODAY's price and whether it's in stock. A price we can't confirm
  //     (page unreadable and our own record older than 6 h) is dropped.
  const recheck = (list: Cand[], n: number) => within(Promise.all(list.slice(0, n).map(async (m) => {
    const p = await within(pagePrice(m.url), 4500, null);
    const c: Cand = { ...m };
    if (p) { if (p.price > 0) c.price = p.price; c.stock = p.stock; return c; }
    if (m.id) {   // one of our own tracked deals
      // (not in our active list ≠ sold out — the discount may just have ended; stock stays unknown)
      return m.checked && Date.now() - Date.parse(m.checked) < 6 * 3600_000 ? { ...c, stock: null } : null;
    }
    return { ...c, stock: null };   // a Google result whose page we may not read: price as Google showed it
  })), 6500, list.slice(0, n).map((m) => ({ ...m, stock: null } as Cand)));
  const [m2, a2] = await Promise.all([recheck(matches, 10), recheck(alike.sort((x, y) => x.price - y.price), 8)]);
  matches = (m2.filter(Boolean) as Cand[]).filter((m) => m.price > price * 0.4 && m.price < price * 2.5);
  alike = (a2.filter(Boolean) as Cand[]).filter((m) => m.price > price * 0.3 && m.price < price * 3);
  const available = matches.filter((m) => m.stock !== false);
  const cheapest = available.length ? available.reduce((a, b) => (b.price < a.price ? b : a)) : null;   // only what can be bought now
  const cheaper: any = cheapest && cheapest.price < price * 0.97
    ? { id: cheapest.id ?? null, store_id: cheapest.store, title: cheapest.title, url: cheapest.url, current_price: cheapest.price, image_url: cheapest.image_url } : null;

  // 2) the AI's estimate of the normal Egyptian price (from the audit, or now)
  let tLow = d.typical_low ? Number(d.typical_low) : null, tHigh = d.typical_high ? Number(d.typical_high) : null;
  let fakeNote: string | null = d.audit_status === "fake" ? d.audit_note : null;
  if (!tHigh && d.audit_status !== "fake") {
    const a = await auditP;
    if (a?.[0]) {
      tLow = a[0].typical_low; tHigh = a[0].typical_high;
      if (a[0].status === "fake") fakeNote = a[0].note;
      await rest("POST", "rpc/apply_audit", { p_rows: a }).catch(() => {});
    }
  }

  const enough = hist.length >= 3 || days >= 3;
  let verdict: string, code: string, score: number | null = null;
  if (cheaper) { code = "cheaper"; verdict = "مايستاهلش — فيه أرخص"; }
  else if (fakeNote || (orig && enough && !origEverCharged && days >= 7 && highest <= price * 1.03)) { code = "fake"; verdict = "الخصم مش موثوق"; }
  else if (cheapest && price <= cheapest.price * 1.01) { code = Number(d.deal_pct) >= 30 ? "excellent" : "good"; verdict = "يستاهل ✓ — صفقة ناجحة، ده أرخص سعر في مصر"; }
  else if (tLow && tHigh && price <= tLow) { code = "excellent"; verdict = "يستاهل ✓ — أقل من سعره المعتاد"; }
  else if (tHigh && price <= tHigh) { code = "good"; verdict = "يستاهل — سعر كويس"; }
  else if (tHigh && price > tHigh * 1.15) { code = "normal"; verdict = "غالي شوية عن سعره المعتاد"; }
  else if (enough && price <= lowest * 1.01 && Number(d.deal_pct) >= 30) { code = "excellent"; verdict = "صفقة ممتازة"; }
  else if (enough && price <= lowest * 1.05) { code = "good"; verdict = "سعر جيد"; }
  else if (enough) { code = "normal"; verdict = "خصم عادي، مش أفضل وقت للشراء"; }
  else { code = "good"; verdict = "سعر معقول"; }
  {
    const pos = highest > lowest ? (highest - price) / (highest - lowest) : 0.5;
    const vsTypical = tHigh ? Math.max(-2, Math.min(3, (tHigh - price) / tHigh * 6)) : 0;
    score = code === "cheaper" ? 3 : code === "fake" ? 2 :
      Math.round(Math.min(10, Math.max(0, 4 + pos * 2 + vsTypical + Math.min(2, Number(d.deal_pct ?? 0) / 25))));
  }
  // similar products (clearly labelled «شبهه» in the app), cheapest first
  const webList = alike.sort((x, y) => x.price - y.price).slice(0, 8).map((p) => ({ store: storeName(p.store), title: String(p.title).slice(0, 90),
    price: p.price, url: p.url, image: p.image_url, stock: p.stock ?? null, similar: true }));
  const facts = {
    product: d.title.slice(0, 160), store: STORE_AR[d.store_id] ?? d.store_id, current_price: price, advertised_original: orig,
    discount_pct: Number(d.deal_pct ?? 0), observations: hist.length, days_tracked: Math.round(days * 10) / 10,
    lowest_seen: lowest, highest_seen: highest, original_ever_charged: orig ? origEverCharged : "no original price shown",
    coupon_price: d.best_price ? Number(d.best_price) : null,
    cheaper_elsewhere: cheaper ? { store: storeName(cheaper.store_id), price: Number(cheaper.current_price) } : null,
    same_product_offers: matches.slice(0, 6).map((m) => ({ store: storeName(m.store), price: m.price,
      in_stock: m.stock === false ? "out of stock (sold out)" : m.stock ? "yes" : "unknown", variant: m.note })),
    typical_price_egypt: tHigh ? { low: tLow, high: tHigh, source: "تقدير الذكاء الاصطناعي" } : null,
    similar_products_not_same_model: webList.slice(0, 4).map((w) => ({ title: w.title.slice(0, 60), store: w.store, price: w.price })),
    fake_reason: fakeNote, verdict,
  };
  const g = await within(gemini(
    "انت مساعد تسوق مصري أمين. اكتب 2 إلى 3 جمل قصيرة بالعامية المصرية تشرح الحكم على العرض باستخدام الأرقام المعطاة فقط. " +
    "لو فيه same_product_offers قارن صراحة: نفس المنتج على المتجر الفلاني بكذا وعلى التاني بكذا وهنا بكذا، ولو هنا الأرخص قول إنها صفقة ناجحة ووفّرت كام. " +
    "similar_products_not_same_model دي منتجات شبهه مش نفس الموديل: لو فيه منها أرخص ممكن تذكر واحد بس وتقول صراحة إنه شبهه مش نفسه. " +
    "لو عرض أرخص in_stock بتاعه out of stock قول صراحة إنه أرخص بس خلصان (مش متاح دلوقتي)، ولو variant مكتوب اذكر إنه لون/شكل تاني. " +
    "ممنوع تخترع أسعار أو تواريخ أو معلومات مش موجودة. لو البيانات قليلة قول كده بوضوح.",
    [{ role: "user", text: JSON.stringify(facts) }], { maxTokens: 220, temperature: 0.3 }), 5000, null);
  const fallback = [
    cheaper ? `نفس المنتج تقريباً على ${facts.cheaper_elsewhere!.store} بـ ${Math.round(cheaper.current_price)} ج.م بدل ${Math.round(price)}.` : null,
    !cheaper && available.length ? `نفس المنتج: ${available.slice(0, 3).map((m) => `على ${storeName(m.store)} بـ ${Math.round(m.price)} ج.م`).join("، ")}، وهنا بـ ${Math.round(price)} ج.م — صفقة ناجحة.` : null,
    tHigh ? `سعره المعتاد في مصر تقريباً من ${Math.round(tLow ?? tHigh * 0.8)} لـ ${Math.round(tHigh)} ج.م.` : null,
    fakeNote ? `تنبيه: ${fakeNote}.` : null,
    enough ? `أقل سعر شفناه ${Math.round(lowest)} ج.م وأعلى سعر ${Math.round(highest)} ج.م خلال ${Math.max(1, Math.round(days))} يوم.` :
      null,
    orig && enough && !origEverCharged ? "السعر قبل الخصم ماشفناهوش متباع بيه قبل كده." : null,
  ].filter(Boolean).join(" ");
  // every place selling the same product, cheapest first, with this deal marked "here"
  const offers = [
    { store: storeName(d.store_id), price, url: d.url, here: true },
    ...matches.filter((m) => m.url !== d.url).map((m) => ({ store: storeName(m.store), price: m.price, url: m.url, here: false,
      stock: m.stock ?? null, note: m.note ?? null })),
  ].sort((a, b) => a.price - b.price).slice(0, 8);
  const others = offers.filter((o: any) => !o.here && o.stock !== false);
  // everything else Google Egypt found at a believable price (maybe a close model) — shown separately, cheapest first
  const saving = !cheaper && others.length ? Math.max(0, Math.round(Math.max(...others.map((o) => o.price)) - price)) : 0;
  const result = { v: 7, verdict, code, score, explanation: g?.text ?? fallback, ai: !!g, model: g?.model ?? null, facts, offers, saving, web: webList,
    history: hist.slice(-60).map((h) => ({ at: h.checked_at, price: Number(h.current_price) })),
    cheaper: cheaper ? { id: cheaper.id, store: cheaper.store_id, title: cheaper.title, url: cheaper.url, price: Number(cheaper.current_price), image_url: cheaper.image_url } : null };
  await rest("POST", "deal_verdicts", [{ deal_id: dealId, price, result }], "return=minimal,resolution=merge-duplicates").catch(() => {});
  return result;
}

// ───────── assistant
const DAILY_LIMIT = 40;
async function chat(b: any, uid: string) {
  const msgs: { role: string; text: string }[] = (b.messages ?? []).slice(-10)
    .map((m: any) => ({ role: m.role === "assistant" ? "model" : "user", text: String(m.text ?? "").slice(0, 1500) })).filter((m: any) => m.text);
  const last = [...msgs].reverse().find((m) => m.role === "user")?.text ?? "";
  if (!last) return { reply: "اكتبلي محتاج إيه وأنا أساعدك.", products: [] };
  const n = await rest("POST", "rpc/bump_assistant_usage", { p_user: uid });
  if (Number(n) > DAILY_LIMIT) return { reply: `وصلت للحد اليومي (${DAILY_LIMIT} رسالة). تقدر تسألني تاني بكرة، ولحد ما تقدر تدور بنفسك من صفحة البحث.`, products: [], limited: true };

  // 1) what exactly is the user looking for right now (follow-ups like "هاتلي لينكها" refer to earlier messages)
  const intentAi = await gemini("From this shopping conversation, extract what the user wants to buy NOW. Reply JSON " +
    '{"query": exact product search query in English with brand/model/size if known, or null if no product is asked about, ' +
    '"max_price": number in EGP or null}.', msgs.slice(-6).map((m) => ({ role: m.role as "user" | "model", text: m.text })), { json: true, maxTokens: 120, temperature: 0 });
  let intent: { query: string | null; max_price: number | null } = { query: null, max_price: null };
  try { if (intentAi) intent = JSON.parse(intentAi.text); } catch { /* fallback below */ }
  const en = intent.query ? null : await englishOf(last);
  const searchQ = String(intent.query ?? en ?? last).slice(0, 100);
  const maxPrice = Number(intent.max_price) > 0 ? Number(intent.max_price) : maxPriceOf(last);
  const queryWords = words(searchQ).slice(0, 3);

  // 2) candidates: our deals + live store search + the whole web (Google search through the AI)
  let products: any[] = [];
  if (queryWords.length) {
    const f = [`select=${COLS}`, "active=eq.true", `and=(${queryWords.map(ilikeWord).join(",")})`, "order=deal_pct.desc.nullslast", "limit=12"];
    if (maxPrice) f.push(`current_price=lte.${maxPrice}`);
    products = await rest("GET", `deals?${f.join("&")}`).catch(() => []);
  }
  const wantsShein = /شي ?ان|شي إن|shein/i.test(msgs.slice(-4).map((m) => m.text).join(" "));
  const [liveRaw, web, sheinRaw, sheinCfg] = intent.query || queryWords.length >= 2
    ? await Promise.all([liveOffers(searchQ), webOffers(searchQ, 0), sheinOffers(searchQ),
        rest("GET", "app_config?select=value&key=eq.shein_pricing").then((r: any[]) => r[0]?.value ?? null).catch(() => null)])
    : [[], [], [], null];
  // SHEIN Saudi delivered to Egypt, in pounds (our own price rule: riyal × rate × markup; shipping per order)
  const rate = Number(sheinCfg?.sar_to_egp ?? 14), mult = Number(sheinCfg?.multiplier ?? 1.2), ship = Number(sheinCfg?.delivery_fee_egp ?? 130);
  const sheinList = (sheinRaw as Awaited<ReturnType<typeof sheinOffers>>).map((o, i) => ({ n: `S${i + 1}`, title: o.title, url: o.url,
    image_url: o.image, store: "شي إن السعودية (لحد البيت)", price: o.sar ? Math.round(o.sar * rate * mult) : null, sar: o.sar }));
  let live = [...web, ...liveRaw].filter((o) => !maxPrice || o.price <= maxPrice);

  // 3) keep ONLY the exact thing asked for (no accessories, no other models)
  const cand = [...products.map((p) => ({ t: p.title as string, price: Number(p.current_price) })), ...live.map((o) => ({ t: o.title, price: o.price }))];
  if (cand.length > 4 && searchQ) {
    const keep = await gemini("Keep only candidates that ARE the product the user asked for (same product type, and same brand/model when " +
      "the request names one). Drop accessories, spare parts, cases, mounts and different products. Reply JSON array of kept numbers.",
      [{ role: "user", text: JSON.stringify({ request: searchQ, candidates: cand.map((c, i) => ({ n: i, title: c.t.slice(0, 140), price: c.price })) }) }],
      { json: true, maxTokens: 300, temperature: 0 });
    let ids: number[] | null = null;
    try { const a = keep ? JSON.parse(keep.text) : null; if (Array.isArray(a)) ids = a.map(Number); } catch { /* keep all */ }
    if (ids) {
      const set = new Set(ids), pLen = products.length;
      products = products.filter((_, i) => set.has(i));
      live = live.filter((_, i) => set.has(pLen + i));
    }
  }
  products = products.slice(0, 8);
  live = live.sort((a, b) => a.price - b.price).slice(0, 8);
  const catalog = products.map((p, i) => ({ n: i + 1, title: p.title.slice(0, 120), store: STORE_AR[p.store_id] ?? p.store_id,
    price: Number(p.current_price), before: p.original_price ? Number(p.original_price) : null, discount: Number(p.deal_pct ?? 0),
    coupon_price: p.best_price ? Number(p.best_price) : null }));
  const liveList = live.map((o, i) => ({ n: `L${i + 1}`, title: o.title.slice(0, 120), store: STORE_AR[o.store] ?? o.store, price: o.price }));
  const system = [
    "انت \"مساعد لُقطة\": مساعد ذكي بالعامية المصرية، ودود ومختصر ومفيد. شغلك الأساسي التسوق، بس تقدر تجاوب أي سؤال عام كمان (تقنية، طبخ، نصايح، مقارنات، شرح) من غير ما ترفض.",
    "بتساعد في: ترشيح منتجات حسب الميزانية والاستخدام، المقارنات، شرح المواصفات، المقاسات، وهل العرض يستاهل.",
    "هدفك تفيد المستخدم بأرخص وأحسن مكان يشتري منه المنتج اللي طلبه بالظبط من أي موقع في مصر، مش تسوّق لعروض التطبيق.",
    "عندك قايمتين: عروض من قاعدة بياناتنا، ونتايج بحث في النت كله (جوجل والمتاجر). لما ترشح حاجة اذكر رقمها بين قوسين زي [2] أو [L1] واسم المتجر وسعره كما هو.",
    "اللينكات بتظهر للمستخدم ككروت تحت ردك يدوس عليها تفتح صفحة المتجر على طول — قوله كده. ممنوع تقول إن مفيش لينكات لو القايمة فيها حاجة.",
    "ممنوع تخترع أسعار أو عروض أو روابط. لو القايمة فاضية أو مش مناسبة قول كده بوضوح، واقترح مواصفات يدور عليها أو كلمة بحث أدق.",
    "لما تقول معلومة عامة من معرفتك (مش من القايمة) وضّح إنها معلومة عامة ممكن تختلف.",
    "اسأل سؤال توضيحي واحد بس لو الطلب مش واضح فعلاً (زي الميزانية أو المقاس).",
    `القايمة: ${JSON.stringify(catalog)}`,
    "قارن بين القايمتين وقول الأرخص بوضوح.",
    `نتايج النت (مرتبة من الأرخص): ${JSON.stringify(liveList)}`,
    `منتجات من شي إن السعودية بنوصّلها لحد البيت في مصر (السعر بالجنيه تقريبي قبل اختيار المقاس، + ${ship} ج.م شحن للطلب كله، والطلب من تاب «شي إن» في التطبيق): ${JSON.stringify(sheinList.map(({ n, title, price }) => ({ n, title: title.slice(0, 110), price })))}`,
    wantsShein ? "المستخدم بيسأل عن شي إن: ركّز على منتجات شي إن [S1].. وقارنها بأسعار مصر لو فيه." : "لو منتج من شي إن أرخص من مصر اذكره كاختيار.",
    ...(b.lang === "en" ? ["IMPORTANT: the user chose English. Reply in clear, friendly English."] : []),
    ...(typeof b.profile === "string" && b.profile ? [`اهتمامات المستخدم (اتعلمناها من استخدامه للتطبيق، استخدمها للترشيح): ${b.profile.slice(0, 300)}`] : []),
  ].join("\n");
  const turns: Turn[] = msgs.map((m) => ({ role: m.role as "user" | "model", text: m.text }));
  while (turns.length && turns[0].role !== "user") turns.shift();
  const g = await gemini(system, turns, { maxTokens: 700, temperature: 0.5 });
  const reply = g?.text ?? (products.length
    ? "المساعد الذكي مشغول دلوقتي، بس دي أقرب العروض الحقيقية لطلبك:"
    : "المساعد الذكي مشغول دلوقتي ومالقيتش عروض مطابقة في قاعدة بياناتنا. جرب كلمة بحث تانية من صفحة البحث.");
  const sheinCards = sheinList.filter((o) => o.price).map((o) => ({ store: "shein", title: o.title, url: o.url, price: o.price, image_url: o.image_url, n: o.n }));
  return { reply, products, live: [...live.map((o, i) => ({ ...o, n: `L${i + 1}` })), ...sheinCards], ai: !!g, model: g?.model ?? null };
}

// ───────── phone assist: a phone read one queued Jumia page and sends compact product data (validated here)
async function jumiaRobots(): Promise<Robots | null> {
  const row = (await rest("GET", "robots_cache?select=body,fetched_at&store=eq.jumia"))[0];
  if (row && Date.now() - Date.parse(row.fetched_at) < 86400_000) return new Robots(row.body);
  try {
    const r = await fetch("https://www.jumia.com.eg/robots.txt", { signal: AbortSignal.timeout(15_000) });
    if (!r.ok) return row ? new Robots(row.body) : null;
    const body = await r.text();
    await rest("POST", "robots_cache", [{ store: "jumia", body: body.slice(0, 200_000), fetched_at: new Date().toISOString() }], "return=minimal,resolution=merge-duplicates");
    return new Robots(body);
  } catch { return row ? new Robots(row.body) : null; }
}

async function phoneReport(b: any, uid: string) {
  const tid = Number(b.target_id);
  const claim = (await rest("GET", `phone_reports?select=id&user_id=eq.${uid}&target_id=eq.${tid}&status=eq.claimed&at=gt.${enc(new Date(Date.now() - 10 * 60_000).toISOString())}&order=at.desc&limit=1`))[0];
  if (!claim) return { error: "no claim" };
  const status = ["ok", "blocked", "error"].includes(b.status) ? b.status : "error";
  let saved = 0, events = 0, added = 0;
  const items: any[] = [];
  if (status === "ok") {
    for (const it of (b.items ?? []).slice(0, 80)) {
      const sku = String(it.sku ?? "").slice(0, 40), url = String(it.url ?? "");
      const price = Number(it.price), old = Number(it.old);
      if (!/^[A-Za-z0-9_-]{3,40}$/.test(sku) || !url.startsWith("https://www.jumia.com.eg/")) continue;
      if (!(price >= 5) || !(old > price) || (old - price) / old > 0.9 || old > 5_000_000) continue;
      const img = String(it.image_url ?? "");
      items.push({ id: `jumia:${sku}`, store: "jumia", title: String(it.title ?? "").slice(0, 300), url: url.split("#")[0],
        image_url: /^https:\/\/[a-z0-9.-]*jumia\.is\//.test(img) ? img : null, current_price: price, original_price: old,
        brand: typeof it.brand === "string" ? it.brand.slice(0, 60) : null,
        rating: Number(it.rating) > 0 && Number(it.rating) <= 5 ? Number(it.rating) : null,
        rating_count: Number(it.rating_count) > 0 ? Math.floor(Number(it.rating_count)) : null });
    }
    if (items.length) {
      const r = await rest("POST", "rpc/ingest_deals", { p_items: items, p_min_pct: 10 });
      saved = r.accepted; events = (r.events ?? []).length;
    }
    const robots = await jumiaRobots();
    if (robots) {
      const links = [...new Set<string>((b.links ?? []).map(String))].slice(0, 60)
        .filter((l) => /^\/[a-z0-9-]+\/$/.test(l)).map((l) => `https://www.jumia.com.eg${l}`).filter((u) => robots.ok(u))
        .map((url) => ({ url, kind: "category", depth: 1, label: url.split("/").filter(Boolean).pop() }));
      if (links.length) added = Number(await rest("POST", "rpc/add_targets", { p_store: "jumia", p_rows: links })) || 0;
    }
  }
  await rest("POST", "rpc/finish_target", { p_id: tid, p_status: status, p_items: items.length, p_deals: saved, p_new: events, p_fingerprint: null, p_ms: Number(b.ms) || null });
  await rest("PATCH", `phone_reports?id=eq.${claim.id}`, { status, items: items.length, saved,
    note: `raw=${(b.items ?? []).length} ${String(b.note ?? "").replace(/[^\w=:;., -]/g, "").slice(0, 300)}` }, "return=minimal");
  await rest("POST", "scraper_status", [{ store: "jumia", ok: status === "ok", deals_seen: saved, last_run: new Date().toISOString(),
    message: status === "ok" ? `✓ (من موبايل) ${saved} عرض من ${items.length} · جديد/نزل: ${events} · صفحات جديدة: ${added}` : `⚠️ (من موبايل) ${status}` }],
    "return=minimal,resolution=merge-duplicates");
  return { saved, events, added };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  const uid = userId(req);
  if (!uid) return Response.json({ error: "سجل دخولك الأول" }, { status: 401, headers: CORS });
  try {
    const b = await req.json().catch(() => ({}));
    let out: unknown;
    if (b.action === "search") out = await search(b, uid);
    else if (b.action === "restaurant_menu") out = await restaurantMenu(b);
    else if (b.action === "restaurant_info") out = await restaurantInfo(b);
    else if (b.action === "verify") out = await verify(String(b.deal_id ?? ""));
    else if (b.action === "chat") out = await chat(b, uid);
    else if (b.action === "status") out = { ai: geminiConfigured() };
    else if (b.action === "image_query") out = await imageQuery(b);
    else if (b.action === "expand") out = await expand(b);
    else if (b.action === "order_deposit") out = await orderDeposit(b, uid);
    else if (b.action === "client_log") {   // in-app browser diagnostics (max 20 short lines per call)
      const rows = (Array.isArray(b.logs) ? b.logs : []).slice(0, 20).map((l: any) => ({ user_id: uid,
        kind: String(l.kind ?? "").slice(0, 30), message: String(l.message ?? "").slice(0, 500),
        url: String(l.url ?? "").replace(/[?#].*$/, "").slice(0, 200), app: String(b.app ?? "").slice(0, 20) }));
      if (rows.length) await rest("POST", "client_logs", rows, "return=minimal");
      out = { ok: rows.length };
    }
    else if (b.action === "phone_report") out = await phoneReport(b, uid);
    else out = { error: "unknown action" };
    return Response.json(out, { headers: CORS });
  } catch (e) {
    console.error(e);
    return Response.json({ error: "حصلت مشكلة، جرب تاني" , detail: String(e).slice(0, 200) }, { status: 500, headers: CORS });
  }
});
