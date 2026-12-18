package app.nexiquar.launcher.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Release GitHub del gioco + selezione dell'APK per edizione: file singolo
 * preferito, parti .partNN solo come fallback. Le due edizioni (vedi
 * {@link Edition}) hanno asset con
 * nomi esatti diversi e non vanno mai confuse: il confronto è sempre
 * ancorato all'intero nome file, mai per prefisso.
 */
public final class Release {
    /** APK edizione TOPPISSIMO (nome storico, mantenuto per compatibilità). */
    public static final String GAME_APK_NAME = Edition.TOPPISSIMO.apkName;

    public final String tag;        // es. "v7.0.0"
    public final String version;    // es. "7.0.0"
    public final String name;
    public final String notes;
    public final String htmlUrl;
    public final List<Asset> assets;

    public static final class Asset {
        public final String name;
        public final String url;      // browser_download_url
        public final long size;
        public final String sha256;   // hex minuscolo o null
        public final int partIndex;   // -1 se file singolo o asset estraneo
        public final Edition edition; // edizione del gioco, null se asset estraneo

        Asset(String name, String url, long size, String sha256, int partIndex, Edition edition) {
            this.name = name; this.url = url; this.size = size;
            this.sha256 = sha256; this.partIndex = partIndex; this.edition = edition;
        }
    }

    private Release(String tag, String name, String notes, String htmlUrl, List<Asset> assets) {
        this.tag = tag;
        this.version = normalizeVersion(tag);
        this.name = name;
        this.notes = notes;
        this.htmlUrl = htmlUrl;
        this.assets = assets;
    }

    public static Release fromJson(String json) {
        Map<String, Object> root = MiniJson.parseObject(json);
        String tag = MiniJson.str(root, "tag_name");
        if (tag == null) throw new IllegalArgumentException("Release senza tag_name");
        List<Asset> assets = new ArrayList<>();
        for (Object o : MiniJson.arr(root, "assets")) {
            Map<String, Object> a = MiniJson.obj(o);
            if (a == null) continue;
            String name = MiniJson.str(a, "name");
            String url = MiniJson.str(a, "browser_download_url");
            if (name == null || url == null) continue;
            String digest = MiniJson.str(a, "digest");
            String sha = null;
            if (digest != null && digest.toLowerCase().startsWith("sha256:")) {
                sha = digest.substring(7).trim().toLowerCase();
                if (!sha.matches("[0-9a-f]{64}")) sha = null;
            }
            Edition edition = null;
            int part = -1;
            for (Edition e : Edition.values()) {
                if (name.equals(e.apkName)) { edition = e; break; }
                Matcher m = partPattern(e).matcher(name);
                if (m.matches()) { edition = e; part = Integer.parseInt(m.group(1)); break; }
            }
            assets.add(new Asset(name, url, MiniJson.lng(a, "size", -1), sha, part, edition));
        }
        String notes = MiniJson.str(root, "body");
        return new Release(tag, MiniJson.str(root, "name"),
                notes == null ? "" : notes, MiniJson.str(root, "html_url"), assets);
    }

    /** Pattern ancorato delle parti di un'edizione: "<apkName>.partNN" e nient'altro. */
    private static Pattern partPattern(Edition e) {
        return Pattern.compile("^" + Pattern.quote(e.apkName) + "\\.part(\\d{2})$");
    }

    /**
     * Asset da scaricare per ottenere l'APK dell'edizione scelta, in ordine.
     * Preferisce sempre il file singolo esatto di quell'edizione, anche se
     * coesistono le parti; solo in sua assenza usa il fallback in parti
     * .partNN (devono partire da part00 ed essere consecutive).
     * Non seleziona mai asset dell'altra edizione, altri .apk (es. il launcher
     * stesso) o pacchetti desktop.
     *
     * @return lista vuota se l'edizione non è presente nella release
     * @throws IllegalStateException se le parti dell'edizione sono incomplete
     */
    public List<Asset> gameApkAssets(Edition edition) {
        for (Asset a : assets) {
            if (a.edition == edition && a.partIndex < 0) return Collections.singletonList(a);
        }
        List<Asset> parts = new ArrayList<>();
        for (Asset a : assets) if (a.edition == edition && a.partIndex >= 0) parts.add(a);
        parts.sort(Comparator.comparingInt(a -> a.partIndex));
        if (parts.isEmpty()) return parts;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).partIndex != i) {
                throw new IllegalStateException(
                        "Parti APK incomplete: manca la parte " + i + " di " + edition.apkName);
            }
        }
        return parts;
    }

    /** Asset APK con uno dei nomi esatti dati (auto-update launcher). */
    public Asset apkAsset(String... names) {
        for (String n : names) for (Asset a : assets) if (a.name.equals(n)) return a;
        return null;
    }

    /** Come {@link #gameApkAssets(Edition)} per l'edizione TOPPISSIMO (compatibilità). */
    public List<Asset> gameApkAssets() {
        return gameApkAssets(Edition.TOPPISSIMO);
    }

    /** True se l'edizione è scaricabile da questa release (singolo o parti complete). */
    public boolean hasEdition(Edition edition) {
        try {
            return !gameApkAssets(edition).isEmpty();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public long totalDownloadSize(List<Asset> list) {
        long total = 0;
        for (Asset a : list) if (a.size > 0) total += a.size;
        return total;
    }

    public static String normalizeVersion(String v) {
        if (v == null) return "";
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        return v;
    }

    /** Confronto versioni numerico a segmenti: >0 se a più nuova di b. */
    public static int compareVersions(String a, String b) {
        String[] pa = normalizeVersion(a).split("[^0-9]+");
        String[] pb = normalizeVersion(b).split("[^0-9]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            long va = i < pa.length && !pa[i].isEmpty() ? Long.parseLong(pa[i]) : 0;
            long vb = i < pb.length && !pb[i].isEmpty() ? Long.parseLong(pb[i]) : 0;
            if (va != vb) return va > vb ? 1 : -1;
        }
        return 0;
    }
}
