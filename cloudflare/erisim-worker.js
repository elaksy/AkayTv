// AkayTV cihaz sınırı: Cloudflare Worker. Kurulum için cloudflare/KURULUM.txt dosyasına bak.
// Depoya gizli bilgi koyulmaz: ADMIN_KEY Cloudflare'de "Secret" olarak saklanır.
const ACCESS_URL = "https://raw.githubusercontent.com/elaksy/AkayTv/main/access.json";

async function access() {
  const r = await fetch(ACCESS_URL, { cf: { cacheTtl: 60 } });
  if (!r.ok) throw new Error("access.json okunamadı");
  return r.json();
}
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "content-type": "application/json; charset=utf-8" } });

export default {
  async fetch(req, env) {
    const u = new URL(req.url);
    const max = parseInt(env.MAX_DEVICES || "2", 10);
    try {
      if (u.pathname === "/check" && req.method === "POST") {
        const f = await req.formData();
        const id = String(f.get("id") || ""), hash = String(f.get("hash") || ""), dev = String(f.get("dev") || "");
        if (!id || !hash || dev.length < 8 || dev.length > 80) return json({ ok: false, reason: "bad" }, 400);
        const a = await access();
        const revoked = a.revoked || [];
        const ok = (a.codes || []).some((c) => c.id === id && c.hash.toLowerCase() === hash.toLowerCase()) && !revoked.includes(id);
        if (!ok) return json({ ok: false, reason: "invalid" });
        const key = "d:" + id;
        let list = JSON.parse((await env.DEVICES.get(key)) || "[]");
        const now = Date.now();
        const mine = list.find((x) => x.dev === dev);
        if (mine) { mine.t = now; }
        else if (list.length < max) { list.push({ dev, t: now, first: now }); }
        else return json({ ok: false, reason: "limit", max });
        await env.DEVICES.put(key, JSON.stringify(list));
        return json({ ok: true });
      }
      // Yönetim (telefon tarayıcısından): /admin?key=ŞİFRE  → durum, /admin?key=ŞİFRE&reset=k03 → o kodun cihazlarını sıfırla
      if (u.pathname === "/admin") {
        if (!env.ADMIN_KEY || u.searchParams.get("key") !== env.ADMIN_KEY) return new Response("yetkisiz", { status: 403 });
        const reset = u.searchParams.get("reset");
        if (reset) { await env.DEVICES.delete("d:" + reset); return json({ sifirlandi: reset }); }
        const out = {};
        const l = await env.DEVICES.list({ prefix: "d:" });
        for (const k of l.keys) {
          const v = JSON.parse((await env.DEVICES.get(k.name)) || "[]");
          out[k.name.slice(2)] = { cihaz: v.length, son_kullanim: v.map((x) => new Date(x.t).toISOString().slice(0, 16)) };
        }
        return json({ en_fazla: max, kodlar: out });
      }
      return new Response("AkayTV erişim sunucusu", { status: 200 });
    } catch (e) {
      return json({ ok: true, hata: "sunucu hatası, engellenmedi" });
    }
  },
};
