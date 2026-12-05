// Public Telegram bot "لُقطة": anyone can start it and get the best fresh deals (daily digest + search by message).
// Separate from the owner's private orders bot. Token: TELEGRAM_DEALS_BOT_TOKEN (function secret).

const APP_LINK = "https://github.com/MKhElhalawany/deals-masr/releases/latest/download/DealsMasr.apk";
const STORE_AR: Record<string, string> = { amazon: "أمازون", noon: "نون", jumia: "جوميا", townteam: "تاون تيم" };

type Rest = (method: string, path: string, body?: unknown, prefer?: string) => Promise<any>;

export const dealsBotToken = () => Deno.env.get("TELEGRAM_DEALS_BOT_TOKEN") ?? "";

async function tg(method: string, body: unknown): Promise<any> {
  const r = await fetch(`https://api.telegram.org/bot${dealsBotToken()}/${method}`, { method: "POST",
    headers: { "Content-Type": "application/json" }, body: JSON.stringify(body), signal: AbortSignal.timeout(15_000) }).catch(() => null);
  return r ? await r.json().catch(() => null) : null;
}

const esc = (s: string) => s.replace(/[&<>]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;" }[c]!));
const money = (n: number) => Math.round(n).toLocaleString("en-US");

/** Referral links, same rules as the app (app_config "affiliate"); loaded once per run. */
let AFF: Record<string, Record<string, string>> | null = null;
async function loadAff(rest: Rest) {
  if (AFF) return;
  AFF = (await rest("GET", "app_config?select=value&key=eq.affiliate", undefined, "").catch(() => []))?.[0]?.value ?? {};
}
export function affLink(url: string, id?: string): string {
  try {
    const u = new URL(url);
    const host = u.hostname.toLowerCase().replace(/^www\./, "");
    const r = Object.entries(AFF ?? {}).find(([k]) => host === k || host.endsWith("." + k))?.[1];
    if (!r) return url;
    if (r.casid && host.endsWith("jumia.com.eg")) {
      const label = `casid*${r.casid}^type*jforce`;
      const web = `${u.origin}${u.pathname}?utm_source=JFORCE&utm_medium=JF_Affiliate&utm_campaign=JF_Affiliate_EG&adj_label=${label}`;
      const enc = (x: string) => encodeURIComponent(x).replace(/\*/g, "%2A");
      const sku = id?.startsWith("jumia:") ? id.slice(6) : "";
      if (!/^[A-Z0-9]{12,24}$/.test(sku) || !r.adjust_t) return web.split("adj_label=")[0] + "adj_label=" + enc(label);
      return `https://aal4.adj.st/eg/d/${sku}?adjust_t=${encodeURIComponent(r.adjust_t)}&adjust_campaign=JF_Affiliate_EG` +
        `&adjust_deeplink=${enc(`jumia://eg/d/${sku}?adj_label=${label}`)}&adjust_redirect=${enc(web)}`;
    }
    if (r.wrap?.includes("{url}")) return r.wrap.replace("{url}", encodeURIComponent(url));
    for (const [k, v] of Object.entries(r)) if (k !== "wrap" && v && !u.searchParams.has(k)) u.searchParams.set(k, v);
    return u.toString();
  } catch { return url; }
}

function dealLine(d: any, i: number): string {
  const pct = Math.round(Number(d.deal_pct ?? 0));
  const was = d.original_price ? ` <s>${money(Number(d.original_price))}</s>` : "";
  return `${i + 1}) <b>${esc(String(d.title).slice(0, 80))}</b>\n💰 ${money(Number(d.current_price))} ج.م${was} · -${pct}% · ${STORE_AR[d.store_id] ?? d.store_id}\n<a href="${esc(affLink(d.url, d.id))}">افتح العرض</a>`;
}

const COLS = "id,store_id,title,url,current_price,original_price,deal_pct";

/** The freshest real deals: dropped in the last 24 h, biggest discount first, not flagged as fake. */
async function freshDeals(rest: Rest, n: number, q?: string): Promise<any[]> {
  const f = [`select=${COLS}`, "active=eq.true", "deal_pct=gte.20", "audit_status=neq.fake", `order=deal_pct.desc.nullslast`, `limit=${n}`];
  if (q) {
    for (const w of q.split(/\s+/).filter((x) => x.length >= 2).slice(0, 3)) f.push(`title=ilike.${encodeURIComponent(`*${w.replace(/[(),*]/g, "")}*`)}`);
  } else f.push(`deal_since=gt.${encodeURIComponent(new Date(Date.now() - 24 * 3600_000).toISOString())}`);
  return await rest("GET", `deals?${f.join("&")}`).catch(() => []);
}

const footer = `\n\n📲 كل العروض + شي إن لحد باب بيتك في أبليكيشن لُقطة:\n${APP_LINK}`;

/** The bot was made an admin of a channel → remember it: that channel gets the deals automatically. */
async function channelJoined(u: any, rest: Rest) {
  const chat = u?.chat;
  if (chat?.type !== "channel") return;
  const st = u?.new_chat_member?.status;
  if (st === "administrator") {
    await rest("POST", "app_config", [{ key: "tg_channel", value: { id: chat.id, title: chat.title ?? "", username: chat.username ?? "" } }],
      "return=minimal,resolution=merge-duplicates").catch(() => {});
    await tg("sendMessage", { chat_id: chat.id, text: "🔥 لُقطة هتنزل هنا أقوى عروض مصر أول بأول." });
  } else if (st === "left" || st === "kicked") {
    await rest("DELETE", "app_config?key=eq.tg_channel").catch(() => {});
  }
}

/** Every few hours: the 3 strongest fresh deals not posted yet → the channel, as photos with price and link. */
export async function dealsChannelPost(rest: Rest) {
  await loadAff(rest);
  if (!dealsBotToken()) return { skipped: "no token" };
  const ch = (await rest("GET", "app_config?select=value&key=eq.tg_channel", undefined, "").catch(() => []))?.[0]?.value;
  if (!ch?.id) return { skipped: "no channel yet (make the bot an admin of a channel)" };
  const posted: string[] = (await rest("GET", "app_config?select=value&key=eq.tg_channel_posted", undefined, "").catch(() => []))?.[0]?.value ?? [];
  const deals = (await rest("GET", `deals?select=${COLS},image_url&active=eq.true&deal_pct=gte.40&audit_status=neq.fake&order=deal_pct.desc.nullslast&limit=40` +
    `&deal_since=gt.${encodeURIComponent(new Date(Date.now() - 24 * 3600_000).toISOString())}`).catch(() => []))
    .filter((d: any) => !posted.includes(d.id)).slice(0, 3);
  let sent = 0;
  for (const d of deals) {
    const pct = Math.round(Number(d.deal_pct ?? 0));
    const caption = `🔥 <b>-${pct}%</b> · ${esc(String(d.title).slice(0, 120))}\n💰 <b>${money(Number(d.current_price))} ج.م</b>` +
      (d.original_price ? ` بدل <s>${money(Number(d.original_price))}</s>` : "") + ` · ${STORE_AR[d.store_id] ?? d.store_id}\n\n` +
      `<a href="${esc(affLink(d.url, d.id))}">🛒 افتح العرض</a> · <a href="${APP_LINK}">📲 حمّل لُقطة</a>`;
    const r = d.image_url ? await tg("sendPhoto", { chat_id: ch.id, photo: d.image_url, caption, parse_mode: "HTML" }) : null;
    const ok = r?.ok || (await tg("sendMessage", { chat_id: ch.id, text: caption, parse_mode: "HTML" }))?.ok;
    if (ok) { sent++; posted.push(d.id); }
    await new Promise((res) => setTimeout(res, 1500));
  }
  await rest("POST", "app_config", [{ key: "tg_channel_posted", value: posted.slice(-500) }], "return=minimal,resolution=merge-duplicates").catch(() => {});
  return { channel: ch.title || ch.username || ch.id, sent };
}

/** One message from Telegram (webhook). */
export async function dealsBotUpdate(update: any, rest: Rest) {
  await loadAff(rest);
  if (update?.my_chat_member) return await channelJoined(update.my_chat_member, rest);
  const m = update?.message;
  const chat = m?.chat?.id, text = String(m?.text ?? "").trim();
  if (!chat || m?.chat?.type !== "private" || !text) return { ok: true };
  if (/^\/start/.test(text)) {
    await rest("POST", "tg_subscribers", [{ chat_id: chat, active: true, name: String(m.from?.first_name ?? "").slice(0, 60) }],
      "return=minimal,resolution=merge-duplicates").catch(() => {});
    const top = await freshDeals(rest, 5);
    await tg("sendMessage", { chat_id: chat, parse_mode: "HTML", disable_web_page_preview: true,
      text: `أهلاً بيك في <b>لُقطة</b> 🔥\nهبعتلك كل يوم أحسن العروض اللي نزلت جديد في أمازون ونون وجوميا.\n\n` +
        `✍️ ابعتلي اسم أي منتج (مثلاً: ايرفراير، سماعة، آيفون) وأدورلك على أرخص عرض.\n⛔ /stop لإيقاف الرسايل اليومية.` +
        (top.length ? `\n\n<b>أحسن عروض النهارده:</b>\n\n${top.map(dealLine).join("\n\n")}` : "") + footer });
    return { ok: true };
  }
  if (/^\/stop/.test(text)) {
    await rest("PATCH", `tg_subscribers?chat_id=eq.${chat}`, { active: false }, "return=minimal").catch(() => {});
    await tg("sendMessage", { chat_id: chat, text: "تمام، وقفنا الرسايل اليومية. ابعت /start في أي وقت ترجع." });
    return { ok: true };
  }
  if (/^\/(deals|today)/.test(text)) {
    const top = await freshDeals(rest, 8);
    await tg("sendMessage", { chat_id: chat, parse_mode: "HTML", disable_web_page_preview: true,
      text: top.length ? `<b>🔥 أحسن عروض آخر 24 ساعة</b>\n\n${top.map(dealLine).join("\n\n")}${footer}` : "مفيش عروض جديدة دلوقتي، جرب كمان شوية." });
    return { ok: true };
  }
  // anything else = search
  const found = await freshDeals(rest, 6, text.slice(0, 60));
  await tg("sendMessage", { chat_id: chat, parse_mode: "HTML", disable_web_page_preview: true,
    text: found.length ? `<b>🔎 عروض «${esc(text.slice(0, 40))}»</b>\n\n${found.map(dealLine).join("\n\n")}${footer}`
      : `ملقيتش عروض على «${esc(text.slice(0, 40))}» دلوقتي. جرّب اسم تاني، أو نزّل الأبليكيشن وفعّل التنبيه عليه وهنبلغك أول ما ينزل:\n${APP_LINK}` });
  return { ok: true };
}

/** Daily digest to every subscriber (about 25 messages per second, Telegram's limit). */
export async function dealsBotDigest(rest: Rest) {
  await loadAff(rest);
  if (!dealsBotToken()) return { skipped: "no token" };
  const top = await freshDeals(rest, 8);
  if (!top.length) return { skipped: "no fresh deals" };
  const text = `<b>🔥 عروض النهارده من لُقطة</b>\n\n${top.map(dealLine).join("\n\n")}${footer}`;
  let sent = 0, gone = 0, from = 0;
  for (;;) {
    const subs: { chat_id: number }[] = await rest("GET", `tg_subscribers?select=chat_id&active=eq.true&order=chat_id&limit=1000&offset=${from}`).catch(() => []);
    if (!subs.length) break;
    for (let i = 0; i < subs.length; i += 25) {
      const r = await Promise.all(subs.slice(i, i + 25).map((s) => tg("sendMessage", { chat_id: s.chat_id, text, parse_mode: "HTML", disable_web_page_preview: true })));
      r.forEach((x, k) => { if (x?.ok) sent++; else if (x?.error_code === 403) { gone++; rest("PATCH", `tg_subscribers?chat_id=eq.${subs[i + k].chat_id}`, { active: false }, "return=minimal").catch(() => {}); } });
      await new Promise((res) => setTimeout(res, 1100));
    }
    if (subs.length < 1000) break;
    from += 1000;
  }
  return { sent, gone };
}
