// Restaurants of Egypt from OpenStreetMap (Overpass API, free; data © OpenStreetMap contributors, ODbL).
import { gemini } from "../_shared/gemini.ts";
// One request per kind (restaurant / fast_food / cafe), weekly. Each place → chain key + cuisine group/sub type.

type Rest = (method: string, path: string, body?: unknown, prefer?: string) => Promise<any>;

/** cuisine group → sub types, with the words (OSM cuisine tags + Arabic/English name words) that put a place there */
const RULES: { grp: string; sub: string; words: RegExp }[] = [
  { grp: "مصري", sub: "كشري", words: /koshar|koshary|kushari|كشر/i },
  { grp: "مصري", sub: "كبدة وسجق", words: /liver|kebda|kibda|كبد|سجق|ممبار/i },
  { grp: "مصري", sub: "فول وطعمية", words: /\bful\b|foul|falafel|ta.?ameya|فول|طعمي|فلافل/i },
  { grp: "مصري", sub: "فطير وحواوشي", words: /feteer|fateer|hawawshi|فطير|فطاطري|حواوشي/i },
  { grp: "مصري", sub: "مشاوي وكبابجي", words: /kebab|kabab|grill|kofta|مشوي|مشاوي|كباب|كفتة|حاتي|كبابجي/i },
  { grp: "مصري", sub: "أكل بيتي", words: /egyptian|home.?food|محاشي|أكل بيتي|اكل بيتي|طواجن|مصري/i },
  { grp: "يمني وخليجي", sub: "مندي وكبسة", words: /yemen|mandi|madfoon|kabsa|حضرموت|مندي|مندى|كبسة|يمني|مدفون|حنيذ/i },
  { grp: "شامي ولبناني", sub: "شاورما", words: /shawarma|shawerma|شاورم|شاورمة/i },
  { grp: "شامي ولبناني", sub: "مناقيش وفطاير", words: /manakish|manaeesh|مناقيش|مناقيش/i },
  { grp: "شامي ولبناني", sub: "مشاوي شامي", words: /lebanese|syrian|levant|شامي|سوري|لبناني|دمشق|حلب/i },
  { grp: "فراخ", sub: "فراخ مقرمشة", words: /chicken|fried_chicken|kfc|broast|فراخ|دجاج|بروست|كنتاكي|تشيكن/i },
  { grp: "برجر وساندوتشات", sub: "برجر", words: /burger|برجر|بيرجر/i },
  { grp: "برجر وساندوتشات", sub: "ساندوتشات", words: /sandwich|sub|wrap|hot.?dog|ساندو|سندو/i },
  { grp: "بيتزا وإيطالي", sub: "بيتزا", words: /pizza|بيتزا/i },
  { grp: "بيتزا وإيطالي", sub: "باستا وإيطالي", words: /italian|pasta|إيطالي|ايطالي|باستا/i },
  { grp: "سي فود", sub: "سمك ومأكولات بحرية", words: /seafood|fish|sea.?food|سمك|أسماك|اسماك|جمبري|سي فود|بحري/i },
  { grp: "آسيوي", sub: "صيني", words: /chinese|صيني|chinese/i },
  { grp: "آسيوي", sub: "سوشي وياباني", words: /sushi|japanese|ramen|سوشي|ياباني/i },
  { grp: "آسيوي", sub: "هندي", words: /indian|هندي/i },
  { grp: "آسيوي", sub: "تايلاندي وكوري", words: /thai|korean|asian|تايلاندي|كوري|آسيوي|اسيوي/i },
  { grp: "تركي", sub: "تركي", words: /turkish|doner|تركي|دونر/i },
  { grp: "حلويات وكافيهات", sub: "حلويات", words: /dessert|sweet|ice_cream|ice.?cream|crepe|waffle|حلواني|حلويات|آيس|ايس كريم|كريب|وافل|جيلاتي/i },
  { grp: "حلويات وكافيهات", sub: "كافيه", words: /coffee|cafe|café|كافيه|قهوة|كوفي/i },
  { grp: "عالمي", sub: "عالمي ومشويات", words: /international|steak|american|mexican|french|regional|ستيك|أمريكي|مكسيكي/i },
];
export const GROUPS = [...new Set(RULES.map((r) => r.grp))];

export function classify(tags: Record<string, string>, kind: string): { grp: string; sub: string | null; cuisines: string[] } {
  const cuisines = (tags.cuisine ?? "").toLowerCase().split(/[;,]/).map((x) => x.trim()).filter(Boolean);
  const hay = `${cuisines.join(" ")} ${tags.name ?? ""} ${tags["name:ar"] ?? ""} ${tags["name:en"] ?? ""} ${tags.brand ?? ""}`;
  for (const r of RULES) if (r.words.test(hay)) return { grp: r.grp, sub: r.sub, cuisines };
  if (kind === "cafe") return { grp: "حلويات وكافيهات", sub: "كافيه", cuisines };
  return { grp: "أخرى", sub: null, cuisines };
}

const normAr = (s: string) => s.toLowerCase()
  .replace(/[ً-ْـ]/g, "").replace(/[أإآ]/g, "ا").replace(/ة/g, "ه").replace(/ى/g, "ي")
  .replace(/\s*[-–|(\/،,].*$/, "")                                  // «حضرموت عنتر - فرع المعادي» → «حضرموت عنتر»
  .replace(/(^|\s)(فرع|مطعم|مطاعم|restaurant|resturant|restaurants|cafe|branch)(?=\s|$)/g, " ")
  .replace(/[^a-z0-9؀-ۿ]+/g, " ").replace(/\s+/g, " ").trim();

export function chainOf(tags: Record<string, string>): { chain: string; chainName: string } {
  const disp = (tags["brand:ar"] || tags.brand || tags["name:ar"] || tags.name || "").replace(/\s*[-–|(].*$/, "")
    .replace(/^(مطعم|مطاعم)\s+/, "").trim();
  const key = normAr(tags["brand:ar"] || tags.brand || tags["name:ar"] || tags.name || "");
  return { chain: key || normAr(disp) || "x", chainName: disp || tags.name || "" };
}

/** Egypt in tiles (south, west, north, east) — small enough for a quick Overpass answer each */
const split = (t: [number, number, number, number], rows: number, cols: number): [number, number, number, number][] => {
  const out: [number, number, number, number][] = [];
  const dl = (t[2] - t[0]) / rows, dw = (t[3] - t[1]) / cols;
  for (let i = 0; i < rows; i++) for (let j = 0; j < cols; j++)
    out.push([+(t[0] + i * dl).toFixed(3), +(t[1] + j * dw).toFixed(3), +(t[0] + (i + 1) * dl).toFixed(3), +(t[1] + (j + 1) * dw).toFixed(3)]);
  return out;
};
/** Egypt in tiles (south, west, north, east) — dense cities in small tiles so every Overpass answer is quick */
export const TILES: [number, number, number, number][] = [
  ...split([29.7, 31.0, 30.3, 31.6], 3, 3),            // Cairo / Giza (9)
  [29.7, 31.6, 30.3, 32.5], [30.3, 30.6, 30.75, 31.6],  // Suez road · Qalyubia
  ...split([30.3, 31.6, 31.4, 32.6], 2, 1),            // Ismailia / Port Said
  [30.75, 30.8, 31.6, 31.6],                           // Delta
  ...split([30.6, 29.3, 31.4, 30.8], 2, 2),            // Alexandria / Beheira (4)
  ...split([30.75, 31.6, 31.7, 32.0], 2, 1),           // Damietta / Dakahlia
  ...split([24.0, 30.5, 29.7, 34.0], 3, 1),            // Upper Egypt
  [27.0, 32.6, 31.4, 35.0], [29.0, 24.7, 31.7, 29.3], [29.7, 29.0, 30.3, 31.0],   // Red Sea/Sinai · North coast · Fayoum/west
];

export async function runOsm(rest: Rest, tile: number): Promise<Record<string, unknown>> {
  const t0 = TILES[tile];
  if (!t0) return { error: "tile" };
  const q = `[out:json][timeout:40];area["ISO3166-1"="EG"][admin_level=2]->.eg;nwr["amenity"~"^(restaurant|fast_food|cafe)$"]["name"](area.eg)(${t0.join(",")});out center tags;`;
  let data: any = null;
  const tried: string[] = [];
  for (const host of ["https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter"]) {
    const r = await fetch(host, { method: "POST", signal: AbortSignal.timeout(45_000),
      headers: { "Content-Type": "application/x-www-form-urlencoded", "User-Agent": "Lo2ta-deals-app/1.0 (restaurants directory; weekly)" },
      body: "data=" + encodeURIComponent(q) }).catch((e) => { tried.push(`${host.split("/")[2]}: ${String(e).slice(0, 60)}`); return null; });
    if (r) tried.push(`${host.split("/")[2]}: ${r.status}`);
    if (r?.ok) { data = await r.json().catch(() => null); if (data?.elements) break; }
  }
  if (!data?.elements) return { error: "overpass unavailable", tried };
  return { tile, ...(await ingestOsm(rest, data.elements)) };
}

/** inside Egypt? (the tiles are rectangles: Sinai's touches Israel/Gaza/Aqaba, the west one Libya) */
export function inEgypt(lat: number, lon: number): boolean {
  if (lat < 21.99 || lat > 31.7 || lon < 24.95 || lon > 34.92) return false;
  if (lat > 29.45) {   // the Rafah (31.32, 34.22) → Taba (29.49, 34.90) border line
    const border = 34.90 + (lat - 29.49) * (34.22 - 34.90) / (31.32 - 29.49);
    if (lon > border) return false;
  }
  return true;
}

/** OSM elements (from our own Overpass call, or handed over by the CI runner) → restaurants rows */
export async function ingestOsm(rest: Rest, elements: any[]): Promise<{ places: number }> {
  const rows = [];
  for (const e of elements) {
    const t: Record<string, string> = e.tags ?? {};
    const lat = e.lat ?? e.center?.lat, lon = e.lon ?? e.center?.lon;
    if (!t.name || typeof lat !== "number" || typeof lon !== "number" || !inEgypt(lat, lon)) continue;
    if (/[\u0590-\u05FF]/.test(`${t.name}${t["addr:street"] ?? ""}`) || /^\+?972|^\+?970|^\+?962/.test((t.phone ?? "").replace(/[\s-]/g, ""))) continue;
    const cc = chainOf(t);
    // a generic name («Cafe», «مطعم») is not a chain: such a place stands alone
    const chain = cc.chain.length >= 3 && cc.chain !== "x" ? cc.chain : `${e.type[0]}${e.id}`;
    const chainName = cc.chainName;
    const kind = t.amenity ?? "restaurant";
    const c = classify(t, kind);
    const street = [t["addr:housenumber"], t["addr:street"]].filter(Boolean).join(" ");
    const city = t["addr:city"] || t["addr:suburb"] || t["addr:district"] || null;
    rows.push({
      id: `${e.type[0]}${e.id}`, name: t["name:ar"] || t.name, name_ar: t["name:ar"] ?? null, name_en: t["name:en"] ?? (/[a-z]/i.test(t.name) ? t.name : null),
      chain, chain_name: chainName.slice(0, 80), grp: c.grp, sub: c.sub, cuisines: c.cuisines.slice(0, 8), kind, lat, lon,
      phone: (t.phone || t["contact:phone"] || t["contact:mobile"] || null)?.split(";")[0]?.trim().slice(0, 40) ?? null,
      address: [street, t["addr:suburb"], t["addr:city"]].filter(Boolean).join("، ").slice(0, 200) || null,
      city, website: (t.website || t["contact:website"] || null)?.slice(0, 200) ?? null,
      opening_hours: t.opening_hours?.slice(0, 120) ?? null, delivery: t.delivery === "yes" ? true : t.delivery === "no" ? false : null,
      brand_wikidata: /^Q\d+$/.test(t["brand:wikidata"] ?? "") ? t["brand:wikidata"] : null,
      updated_at: new Date().toISOString(),
    });
  }
  for (let i = 0; i < rows.length; i += 500)
    await rest("POST", "restaurants", rows.slice(i, i + 500), "return=minimal,resolution=merge-duplicates");
  return { places: rows.length };
}

/** Places the word rules couldn't place («أخرى»): the free AI reads the names and puts them in a group / sub type. */
export async function classifyOthersAi(rest: Rest, n = 80): Promise<Record<string, unknown>> {
  const rows: { id: string; name: string; name_en: string | null; kind: string }[] =
    await rest("GET", `restaurants?select=id,name,name_en,kind&grp=eq.${encodeURIComponent("أخرى")}&sub=is.null&limit=${n}`, undefined, "");
  if (!rows?.length) return { done: true };
  const menu = RULES.map((r) => `${r.grp} / ${r.sub}`).filter((x, i, a) => a.indexOf(x) === i).join("\n");
  const g = await gemini("You classify Egyptian restaurants by name. For each numbered place pick ONE line from this list " +
    `(group / sub type):\n${menu}\nIf the name gives no clue, use "أخرى / عام". Reply JSON {"r":[{"n":number,"g":"group","s":"sub"}]}.`,
    [{ role: "user", text: JSON.stringify(rows.map((r, i) => ({ n: i, name: r.name, en: r.name_en, kind: r.kind }))) }],
    { json: true, maxTokens: 2500, temperature: 0 });
  if (!g) return { error: "ai busy" };
  let out: { n: number; g: string; s: string }[] = [];
  try { out = JSON.parse(g.text).r ?? []; } catch { return { error: "ai reply" }; }
  const ok = new Set(RULES.map((r) => `${r.grp}|${r.sub}`));
  let done = 0;
  for (const o of out) {
    const r = rows[Number(o.n)]; if (!r) continue;
    const pair = ok.has(`${o.g}|${o.s}`) ? { grp: o.g, sub: o.s } : { grp: "أخرى", sub: "عام" };
    await rest("PATCH", `restaurants?id=eq.${encodeURIComponent(r.id)}`, pair);
    done++;
  }
  // anything the AI skipped: mark as looked at so the next batch moves on
  const seen = new Set(out.map((o) => Number(o.n)));
  for (const [i, r] of rows.entries()) if (!seen.has(i)) await rest("PATCH", `restaurants?id=eq.${encodeURIComponent(r.id)}`, { sub: "عام" });
  return { classified: done, batch: rows.length };
}

/** Brand logos from Wikidata (P154 "logo image" → Wikimedia Commons), for chains OSM links to a Wikidata brand. */
export async function fetchLogos(rest: Rest, n = 40): Promise<Record<string, unknown>> {
  const rows: { brand_wikidata: string }[] = await rest("GET",
    `restaurants?select=brand_wikidata&logo=is.null&brand_wikidata=not.is.null&limit=400`, undefined, "");
  const ids = [...new Set((rows ?? []).map((r) => r.brand_wikidata))].slice(0, n);
  if (!ids.length) return { done: true };
  const r = await fetch(`https://www.wikidata.org/w/api.php?action=wbgetentities&ids=${ids.join("|")}&props=claims&format=json`,
    { signal: AbortSignal.timeout(20000), headers: { "User-Agent": "Lo2ta-deals-app/1.0 (restaurant logos)" } }).catch(() => null);
  const ents = r?.ok ? (await r.json()).entities ?? {} : {};
  let set = 0;
  for (const id of ids) {
    const file = ents[id]?.claims?.P154?.[0]?.mainsnak?.datavalue?.value;
    const logo = typeof file === "string" ? `https://commons.wikimedia.org/wiki/Special:FilePath/${encodeURIComponent(file.replace(/ /g, "_"))}?width=160` : "none";
    await rest("PATCH", `restaurants?brand_wikidata=eq.${id}&logo=is.null`, { logo });
    if (logo !== "none") set++;
  }
  return { checked: ids.length, logos: set };
}
