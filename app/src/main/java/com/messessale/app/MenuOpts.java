package com.messessale.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** ตัวเลือกของเมนู (เช่น ผ่ากุ้ง, ชีส +40) — ดึงจากเมนูหน้าเว็บ (ซึ่งมาจาก Option group ของ Wongnai POS)
 *  ตัวเลือกที่เลือกจะเก็บเป็นคำในโน้ตของเมนู คั่นด้วย " · " → POS ออเดอร์ใช้คำนี้กดตัวเลือกให้อัตโนมัติ */
public class MenuOpts {
    private static final String K = "web_menu_json";
    private static Context app;
    private static Map<String, List<String[]>> map;   // ชื่อย่อเมนู → [{ชื่อตัวเลือก, ราคาเพิ่ม}]
    private static Map<String, List<String[]>> mapNoTag = new HashMap<>();   // ชื่อย่อแบบตัดป้าย [..] → ตัวเลือก
    private static boolean tried = false;

    public static void init(Context c) { app = c.getApplicationContext(); }

    /** ชื่อแบบย่อไว้เทียบ (ชื่อใน Messes กับใน Wongnai POS สะกดไม่เหมือนกัน) */
    static String key(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase().replace("[", "").replace("]", "").replace("ไซต์", "").replace("ไซส์", "").replaceAll("\\s+", "");
    }

    /** ชื่อแบบย่อ โดยตัดป้ายในวงเล็บเหลี่ยมทิ้งทั้งก้อน เช่น "[ แกะ S ] ข้าวหน้ากุ้งแกะไซต์ S" → "ข้าวหน้ากุ้งแกะs" */
    static String keyNoTag(String s) { return s == null ? "" : key(s.replaceAll("\\[[^\\]]*\\]", " ")); }

    /** สองชื่อนี้คือเมนูเดียวกันไหม (ตรงแบบย่อ หรือ ตรงเมื่อตัดป้าย [..] ออก) — ไม่เทียบแบบ "มีคำอยู่ข้างใน" */
    static boolean same(String a, String b) {
        String ka = key(a), kb = key(b);
        if (ka.isEmpty() || kb.isEmpty()) return false;
        if (ka.equals(kb)) return true;
        if (ka.length() < 4 || kb.length() < 4) return false;
        String ta = keyNoTag(a), tb = keyNoTag(b);
        return (!tb.isEmpty() && tb.equals(ka)) || (!ta.isEmpty() && ta.equals(kb)) || (!ta.isEmpty() && ta.equals(tb));
    }

    /** เก็บเมนูเว็บล่าสุด (เรียกหลังดึงจากคลาวด์) */
    public static void store(Context c, String menuJson) {
        try { Store.prefs(c).edit().putString(K, menuJson == null ? "" : menuJson).apply(); } catch (Exception ignored) {}
        map = null;
    }

    private static void load() {
        if (map != null) return;
        Map<String, List<String[]>> m = new HashMap<>(), mt = new HashMap<>();
        String raw = "";
        try { if (app != null) raw = Store.prefs(app).getString(K, ""); } catch (Exception ignored) {}
        try {
            if (raw != null && raw.trim().startsWith("{")) {
                JSONArray cats = new JSONObject(raw).optJSONArray("cats");
                if (cats != null) for (int i = 0; i < cats.length(); i++) {
                    JSONObject cat = cats.optJSONObject(i); if (cat == null) continue;
                    JSONArray its = cat.optJSONArray("items"); if (its == null) continue;
                    for (int j = 0; j < its.length(); j++) {
                        JSONObject it = its.optJSONObject(j); if (it == null) continue;
                        JSONArray os = it.optJSONArray("opts"); if (os == null || os.length() == 0) continue;
                        List<String[]> l = new ArrayList<>();
                        for (int k = 0; k < os.length(); k++) {
                            JSONObject o = os.optJSONObject(k); if (o == null) continue;
                            String n = o.optString("name", "").trim(); if (n.isEmpty()) continue;
                            l.add(new String[]{ n, String.valueOf(o.optInt("price", 0)) });
                        }
                        if (!l.isEmpty()) { m.put(key(it.optString("name")), l); String tk = keyNoTag(it.optString("name")); if (!tk.isEmpty()) mt.put(tk, l); }
                    }
                }
            }
        } catch (Exception ignored) {}
        map = m; mapNoTag = mt;
        if (m.isEmpty() && !tried && app != null) {   // ยังไม่เคยมีข้อมูล → ดึงเบื้องหลัง 1 ครั้ง
            tried = true;
            new Thread(() -> { try { PosSender.fetchWebMenu(app); } catch (Exception ignored) {} }).start();
        }
    }

    private static final List<String[]> NONE = new ArrayList<>();
    private static final List<String[]> CUT_ONLY = new ArrayList<>();
    static { CUT_ONLY.add(new String[]{ "ผ่ากุ้ง", "0" }); }

    /** ตัวเลือกของเมนูนี้ ([] = ไม่มี) */
    public static List<String[]> of(String itemName) {
        load();
        String k = key(itemName);
        if (k.isEmpty()) return NONE;
        List<String[]> ex = map.get(k);
        if (ex != null) return ex;
        List<String[]> best = null; int hits = 0;
        String kt = keyNoTag(itemName);
        if (k.length() >= 4) for (Map.Entry<String, List<String[]>> e : mapNoTag.entrySet()) {
            if (e.getKey().equals(k) || (!kt.isEmpty() && e.getKey().equals(kt))) { hits++; best = e.getValue(); }
        }
        if (best != null && hits == 1) return best;
        if (map.isEmpty() && k.startsWith("กุ้งเผา")) return CUT_ONLY;   // ยังดึงเมนูเว็บไม่ได้ → อย่างน้อยกุ้งเผามี "ผ่ากุ้ง"
        return NONE;
    }

    private static List<String> tokens(String note) {
        List<String> out = new ArrayList<>();
        if (note == null) return out;
        for (String t : note.split("·")) { String s = t.trim(); if (!s.isEmpty()) out.add(s); }
        return out;
    }

    public static boolean has(String note, String opt) { return tokens(note).contains(opt); }

    /** สลับเลือก/ไม่เลือกตัวเลือก แล้วคืนโน้ตใหม่ (ตัวเลือกอยู่หน้า โน้ตพิมพ์เองอยู่หลัง) */
    public static String toggle(String note, String opt) {
        List<String> t = tokens(note);
        if (t.contains(opt)) t.remove(opt); else t.add(0, opt);
        return android.text.TextUtils.join(" · ", t);
    }

    /** ราคาเพิ่มต่อ 1 ชิ้น จากตัวเลือกที่เลือกไว้ในโน้ต */
    public static int extraOf(MenuData.Item it) {
        if (it == null || it.note == null || it.note.isEmpty()) return 0;
        List<String[]> os = of(it.name);
        if (os.isEmpty()) return 0;
        List<String> t = tokens(it.note);
        int x = 0;
        for (String[] o : os) if (t.contains(o[0])) { try { x += Integer.parseInt(o[1]); } catch (Exception ignored) {} }
        return x;
    }
}
