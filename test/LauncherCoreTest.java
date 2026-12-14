import app.nexiquar.launcher.core.Downloader;
import app.nexiquar.launcher.core.Edition;
import app.nexiquar.launcher.core.MiniJson;
import app.nexiquar.launcher.core.Release;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.net.URLStreamHandlerFactory;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** Test JVM del core launcher: parsing release, selezione asset, download+ricompattazione. */
public class LauncherCoreTest {
    static int checks = 0;

    static void check(boolean cond, String label) {
        checks++;
        if (!cond) throw new AssertionError("FALLITO: " + label);
        System.out.println("OK  " + label);
    }

    static String sha256(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest(data)) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    public static void main(String[] args) throws Exception {
        // ---------- MiniJson ----------
        Map<String, Object> m = MiniJson.parseObject(
                "{\"a\":\"citt\\u00e0 \\uD83D\\uDE00 \\\"x\\\"\",\"n\":-12.5e2,\"b\":true,\"z\":null,"
                        + "\"arr\":[1,\"due\",{\"k\":3}]}");
        check("città 😀 \"x\"".equals(m.get("a")), "MiniJson unicode/escape/surrogate");
        check(((Number) m.get("n")).doubleValue() == -1250.0, "MiniJson numeri");
        check(Boolean.TRUE.equals(m.get("b")) && m.containsKey("z"), "MiniJson bool/null");

        // ---------- Confronto versioni ----------
        check(Release.compareVersions("7.0.0", "6.9.9") > 0, "versione 7.0.0 > 6.9.9");
        check(Release.compareVersions("v7.0.1", "7.0.0") > 0, "versione v7.0.1 > 7.0.0");
        check(Release.compareVersions("7.0", "7.0.0") == 0, "versione 7.0 == 7.0.0");
        check(Release.compareVersions("6.0.0", "7.0.0") < 0, "versione 6 < 7");

        // ---------- Payload finto diviso in 3 parti ----------
        byte[] payload = new byte[3_500_000];
        new Random(42).nextBytes(payload);
        byte[][] parts = {
                Arrays.copyOfRange(payload, 0, 1_500_000),
                Arrays.copyOfRange(payload, 1_500_000, 3_000_000),
                Arrays.copyOfRange(payload, 3_000_000, payload.length),
        };

        // Trasporto finto in-memory (la sandbox blocca i socket locali):
        // redirect, Range e un taglio di connessione simulato su part01.
        FakeTransport.register(parts);
        String base = "testhttp://launcher.test";

        try {
            // ---------- Release con parti (mescolate, con asset estranei) ----------
            String json = "{"
                    + "\"tag_name\":\"v8.0.0\",\"name\":\"Bangboo v8\","
                    + "\"body\":\"Novit\\u00e0: grafica \\\"MUA\\\"\\nseconda riga\","
                    + "\"html_url\":\"https://github.com/x/y/releases/tag/v8.0.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt-8.0.0.AppImage.part00", base + "/nope", 10, null) + ","
                    + asset("Nexiquar-Launcher-Android.apk", base + "/launcher", 158000, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part02", base + "/redir/Bangboo-Denny-Hunt.apk.part02",
                            parts[2].length, sha256(parts[2])) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/redir/Bangboo-Denny-Hunt.apk.part00",
                            parts[0].length, sha256(parts[0])) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part01", base + "/Bangboo-Denny-Hunt.apk.part01",
                            parts[1].length, sha256(parts[1]))
                    + "]}";
            Release r = Release.fromJson(json);
            check("8.0.0".equals(r.version), "release versione normalizzata");
            check(r.notes.contains("Novità"), "release note con unicode");
            List<Release.Asset> selected = r.gameApkAssets();
            check(selected.size() == 3
                    && selected.get(0).partIndex == 0
                    && selected.get(1).partIndex == 1
                    && selected.get(2).partIndex == 2, "selezione parti in ordine, launcher escluso");
            check(r.totalDownloadSize(selected) == payload.length, "dimensione totale parti");

            // ---------- Download + ricompattazione (con taglio e ripresa) ----------
            File dir = Files.createTempDirectory("launcher-test").toFile();
            File dest = new File(dir, "Bangboo-Denny-Hunt.apk");
            long[] lastProgress = {0};
            File out = new Downloader().downloadAndAssemble(selected, dir, dest,
                    new Downloader.Listener() {
                        @Override public void onProgress(long done, long total, double speed, String f) {
                            if (done < lastProgress[0]) throw new AssertionError("progresso non monotono");
                            lastProgress[0] = done;
                        }
                        @Override public void onStatus(String s) { System.out.println("   stato: " + s); }
                    });
            check(out.length() == payload.length, "APK ricompattato dimensione corretta");
            check(sha256(Files.readAllBytes(out.toPath())).equals(sha256(payload)),
                    "APK ricompattato identico all'originale (SHA-256)");
            check(FakeTransport.hits("/Bangboo-Denny-Hunt.apk.part01") >= 2, "ripresa dopo taglio connessione");

            // ---------- APK singolo preferito alle parti ----------
            String jsonSingle = "{\"tag_name\":\"v8.0.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/x", 5, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk", base + "/y", 123, null) + "]}";
            List<Release.Asset> single = Release.fromJson(jsonSingle).gameApkAssets();
            check(single.size() == 1 && single.get(0).name.equals("Bangboo-Denny-Hunt.apk"),
                    "APK singolo preferito");

            // ---------- Parti incomplete ----------
            String jsonMissing = "{\"tag_name\":\"v8.0.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/x", 5, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part02", base + "/z", 5, null) + "]}";
            boolean threw = false;
            try { Release.fromJson(jsonMissing).gameApkAssets(); }
            catch (IllegalStateException e) { threw = true; }
            check(threw, "parti incomplete rilevate");

            // ---------- SHA errato respinto ----------
            String badSha = "0".repeat(64);
            String jsonBad = "{\"tag_name\":\"v8.0.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/Bangboo-Denny-Hunt.apk.part00",
                            parts[0].length, badSha) + "]}";
            boolean shaThrew = false;
            try {
                new Downloader().downloadAndAssemble(Release.fromJson(jsonBad).gameApkAssets(),
                        dir, new File(dir, "bad.apk"), null);
            } catch (java.io.IOException e) {
                shaThrew = e.getMessage() != null && e.getMessage().contains("SHA-256");
            }
            check(shaThrew, "SHA-256 errato respinto dopo tentativi");

            // ---------- Due edizioni, asset misti: mai confonderle ----------
            // TOPPISSIMO in 2 parti, Ottimizzata singola (+ una sua parte da
            // ignorare), launcher, pacchetti desktop e nomi-trappola.
            String jsonMixed = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Nexiquar-Launcher-Android.apk", base + "/launcher", 160000, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 111, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part01", base + "/t1", 200, null) + ","
                    + asset("Bangboo-Denny-Hunt-8.1.0.AppImage.part00", base + "/d0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt_8.1.0_amd64.deb.part00", base + "/d1", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Windows.zip.part00", base + "/d2", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-source.tar.gz.part00", base + "/d3", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.bak", base + "/x1", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt2.apk", base + "/x2", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata2.apk", base + "/x3", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part00.sha256", base + "/x4", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/t0", 100, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk", base + "/ott", 150, null)
                    + "]}";
            Release mixed = Release.fromJson(jsonMixed);
            List<Release.Asset> topp = mixed.gameApkAssets(Edition.TOPPISSIMO);
            check(topp.size() == 2
                    && topp.get(0).name.equals("Bangboo-Denny-Hunt.apk.part00")
                    && topp.get(1).name.equals("Bangboo-Denny-Hunt.apk.part01")
                    && mixed.totalDownloadSize(topp) == 300,
                    "misti: TOPPISSIMO = solo le sue 2 parti");
            List<Release.Asset> ott = mixed.gameApkAssets(Edition.OTTIMIZZATA);
            check(ott.size() == 1
                    && ott.get(0).name.equals("Bangboo-Denny-Hunt-Ottimizzata.apk")
                    && mixed.totalDownloadSize(ott) == 150,
                    "misti: Ottimizzata = APK singolo preferito alle sue parti");
            check(mixed.hasEdition(Edition.TOPPISSIMO) && mixed.hasEdition(Edition.OTTIMIZZATA),
                    "misti: entrambe le edizioni presenti");

            // Al contrario: TOPPISSIMO singolo, Ottimizzata in 3 parti mescolate.
            String jsonMixed2 = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part02", base + "/o2", 30, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk", base + "/topp", 999, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/t0", 100, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 10, null) + ","
                    + asset("Nexiquar-Launcher-Android.apk.part00", base + "/l0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part01", base + "/o1", 20, null)
                    + "]}";
            Release mixed2 = Release.fromJson(jsonMixed2);
            List<Release.Asset> topp2 = mixed2.gameApkAssets(Edition.TOPPISSIMO);
            check(topp2.size() == 1 && topp2.get(0).name.equals("Bangboo-Denny-Hunt.apk"),
                    "misti 2: TOPPISSIMO singolo preferito, parti Ottimizzata ignorate");
            List<Release.Asset> ott2 = mixed2.gameApkAssets(Edition.OTTIMIZZATA);
            check(ott2.size() == 3 && ott2.get(0).partIndex == 0 && ott2.get(2).partIndex == 2
                    && mixed2.totalDownloadSize(ott2) == 60,
                    "misti 2: Ottimizzata = le sue 3 parti in ordine");

            // Edizione assente: lista vuota, l'altra resta scaricabile.
            String jsonOnlyOtt = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part01", base + "/o1", 10, null) + "]}";
            Release onlyOtt = Release.fromJson(jsonOnlyOtt);
            check(onlyOtt.gameApkAssets(Edition.TOPPISSIMO).isEmpty()
                    && !onlyOtt.hasEdition(Edition.TOPPISSIMO)
                    && onlyOtt.gameApkAssets(Edition.OTTIMIZZATA).size() == 2,
                    "solo Ottimizzata: TOPPISSIMO assente, Ottimizzata ok");
            String jsonOnlyTopp = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk", base + "/t", 10, null) + "]}";
            Release onlyTopp = Release.fromJson(jsonOnlyTopp);
            check(onlyTopp.gameApkAssets(Edition.OTTIMIZZATA).isEmpty()
                    && !onlyTopp.hasEdition(Edition.OTTIMIZZATA)
                    && onlyTopp.hasEdition(Edition.TOPPISSIMO),
                    "solo TOPPISSIMO: Ottimizzata assente, TOPPISSIMO ok");

            // Parti incomplete di un'edizione non bloccano l'altra.
            String jsonBrokenOtt = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk", base + "/t", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part02", base + "/o2", 10, null) + "]}";
            Release brokenOtt = Release.fromJson(jsonBrokenOtt);
            boolean ottThrew = false;
            try { brokenOtt.gameApkAssets(Edition.OTTIMIZZATA); }
            catch (IllegalStateException e) { ottThrew = true; }
            check(ottThrew && !brokenOtt.hasEdition(Edition.OTTIMIZZATA)
                    && brokenOtt.hasEdition(Edition.TOPPISSIMO),
                    "Ottimizzata incompleta rilevata, TOPPISSIMO ok");
            String jsonBrokenTopp = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk.part01", base + "/t1", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk", base + "/o", 10, null) + "]}";
            Release brokenTopp = Release.fromJson(jsonBrokenTopp);
            boolean toppThrew = false;
            try { brokenTopp.gameApkAssets(Edition.TOPPISSIMO); }
            catch (IllegalStateException e) { toppThrew = true; }
            check(toppThrew && brokenTopp.hasEdition(Edition.OTTIMIZZATA),
                    "TOPPISSIMO senza part00 rilevato, Ottimizzata ok");
            String jsonDup = "{\"tag_name\":\"v8.1.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0b", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part01", base + "/o1", 10, null) + "]}";
            boolean dupThrew = false;
            try { Release.fromJson(jsonDup).gameApkAssets(Edition.OTTIMIZZATA); }
            catch (IllegalStateException e) { dupThrew = true; }
            check(dupThrew, "parte duplicata rilevata");

            // Identità edizioni.
            check(Edition.fromId("toppissimo") == Edition.TOPPISSIMO
                    && Edition.fromId("ottimizzata") == Edition.OTTIMIZZATA
                    && Edition.fromId(null) == null && Edition.fromId("boh") == null
                    && Edition.TOPPISSIMO.other() == Edition.OTTIMIZZATA
                    && Edition.OTTIMIZZATA.apkName.equals("Bangboo-Denny-Hunt-Ottimizzata.apk"),
                    "Edition.fromId/other/nomi asset esatti");

            // ---------- File unico + parti coesistenti: il singolo vince (entrambe) ----------
            // Parti volutamente incomplete/sbagliate: se il singolo c'è, non
            // devono né essere scelte né far fallire la selezione.
            String jsonBothSingleParts = "{\"tag_name\":\"v8.3.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/t0", 100, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part01", base + "/o1", 20, null) + ","
                    + asset("Nexiquar-Launcher-Android.apk", base + "/launcher", 160000, null) + ","
                    + asset("Bangboo-Denny-Hunt-Windows.zip", base + "/win", 500, null) + ","
                    + asset("Bangboo-Denny-Hunt-macOS-arm64.zip", base + "/mac", 500, null) + ","
                    + asset("Bangboo-Denny-Hunt-8.3.0.AppImage", base + "/lin", 500, null) + ","
                    + asset("bangboo-denny-hunt_8.3.0_amd64.deb", base + "/deb", 500, null) + ","
                    + asset("Bangboo-Denny-Hunt-sorgente-v8.3.0.zip", base + "/src", 500, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk", base + "/ott", 222, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk", base + "/topp", 1111, null)
                    + "]}";
            Release bothSingle = Release.fromJson(jsonBothSingleParts);
            List<Release.Asset> bsTopp = bothSingle.gameApkAssets(Edition.TOPPISSIMO);
            check(bsTopp.size() == 1 && bsTopp.get(0).name.equals("Bangboo-Denny-Hunt.apk")
                    && bothSingle.totalDownloadSize(bsTopp) == 1111,
                    "singolo+parti coesistenti: TOPPISSIMO = file unico, parti ignorate");
            List<Release.Asset> bsOtt = bothSingle.gameApkAssets(Edition.OTTIMIZZATA);
            check(bsOtt.size() == 1
                    && bsOtt.get(0).name.equals("Bangboo-Denny-Hunt-Ottimizzata.apk")
                    && bothSingle.totalDownloadSize(bsOtt) == 222,
                    "singolo+parti coesistenti: Ottimizzata = file unico, parti incomplete ignorate");

            // ---------- Solo parti (fallback release 8.3.0): entrambe le edizioni ----------
            String jsonOnlyParts = "{\"tag_name\":\"v8.3.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part01", base + "/o1", 20, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part02", base + "/t2", 30, null) + ","
                    + asset("Nexiquar-Launcher-Android.apk.part00", base + "/l0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/t0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part01", base + "/t1", 20, null)
                    + "]}";
            Release onlyParts = Release.fromJson(jsonOnlyParts);
            List<Release.Asset> opTopp = onlyParts.gameApkAssets(Edition.TOPPISSIMO);
            check(opTopp.size() == 3 && opTopp.get(0).partIndex == 0
                    && opTopp.get(1).partIndex == 1 && opTopp.get(2).partIndex == 2
                    && onlyParts.totalDownloadSize(opTopp) == 60,
                    "solo parti: TOPPISSIMO = fallback part00..part02 in ordine");
            List<Release.Asset> opOtt = onlyParts.gameApkAssets(Edition.OTTIMIZZATA);
            check(opOtt.size() == 2 && opOtt.get(0).partIndex == 0 && opOtt.get(1).partIndex == 1
                    && onlyParts.totalDownloadSize(opOtt) == 30,
                    "solo parti: Ottimizzata = fallback part00..part01 in ordine");

            // ---------- Singolo dell'altra edizione mai confuso ----------
            // TOPPISSIMO solo in parti + Ottimizzata singola: TOPPISSIMO deve
            // usare le SUE parti, non l'APK singolo Ottimizzata (e viceversa).
            String jsonCross1 = "{\"tag_name\":\"v8.3.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk", base + "/ott", 222, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part00", base + "/t0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part01", base + "/t1", 20, null) + "]}";
            Release cross1 = Release.fromJson(jsonCross1);
            check(cross1.gameApkAssets(Edition.TOPPISSIMO).size() == 2
                    && cross1.gameApkAssets(Edition.OTTIMIZZATA).size() == 1
                    && cross1.gameApkAssets(Edition.OTTIMIZZATA).get(0).name
                            .equals("Bangboo-Denny-Hunt-Ottimizzata.apk"),
                    "singolo altra edizione: TOPPISSIMO usa le sue parti, non l'Ottimizzata singola");
            String jsonCross2 = "{\"tag_name\":\"v8.3.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk", base + "/topp", 1111, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part00", base + "/o0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part01", base + "/o1", 20, null) + "]}";
            Release cross2 = Release.fromJson(jsonCross2);
            check(cross2.gameApkAssets(Edition.OTTIMIZZATA).size() == 2
                    && cross2.gameApkAssets(Edition.TOPPISSIMO).size() == 1
                    && cross2.gameApkAssets(Edition.TOPPISSIMO).get(0).name
                            .equals("Bangboo-Denny-Hunt.apk"),
                    "singolo altra edizione: Ottimizzata usa le sue parti, non la TOPPISSIMO singola");

            // Nomi quasi uguali / parti malformate: mai selezionati.
            String jsonTraps = "{\"tag_name\":\"v8.3.0\",\"assets\":["
                    + asset("Bangboo-Denny-Hunt.apk.part0", base + "/x0", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk.part000", base + "/x1", 10, null) + ","
                    + asset("bangboo-denny-hunt.apk", base + "/x2", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt-Ottimizzata.apk.part1", base + "/x3", 10, null) + ","
                    + asset("Bangboo-Denny-Hunt.apk ", base + "/x4", 10, null) + "]}";
            Release traps = Release.fromJson(jsonTraps);
            check(traps.gameApkAssets(Edition.TOPPISSIMO).isEmpty()
                    && traps.gameApkAssets(Edition.OTTIMIZZATA).isEmpty()
                    && !traps.hasEdition(Edition.TOPPISSIMO)
                    && !traps.hasEdition(Edition.OTTIMIZZATA),
                    "trappole: part0/part000/minuscole/spazio finale mai selezionati");

            // ---------- Raccomandazione automatica ----------
            check(Edition.recommend(gib(6), "Xiaomi", "Redmi Note 10 Pro", 31)
                    == Edition.OTTIMIZZATA, "consiglio: Redmi Note 10 Pro 6GB -> Ottimizzata");
            check(Edition.recommend(gib(8), "Xiaomi", "Redmi Note 10 Pro", 31)
                    == Edition.OTTIMIZZATA, "consiglio: Redmi Note 8GB -> Ottimizzata (fascia media)");
            check(Edition.recommend(gib(8), "Xiaomi", "M2101K6G", 31)
                    == Edition.OTTIMIZZATA, "consiglio: codice Redmi Note 10 Pro -> Ottimizzata");
            check(Edition.recommend(gib(12), "samsung", "SM-S931B", 35)
                    == Edition.TOPPISSIMO, "consiglio: Samsung S25 (SM-S931B) 12GB -> TOPPISSIMO");
            check(Edition.recommend(gib(12), "samsung", "Galaxy S25 Ultra", 35)
                    == Edition.TOPPISSIMO, "consiglio: Galaxy S25 Ultra -> TOPPISSIMO");
            check(Edition.recommend(gib(8), "samsung", "SM-A556B", 34)
                    == Edition.OTTIMIZZATA, "consiglio: Galaxy A55 8GB -> Ottimizzata");
            check(Edition.recommend(gib(8), "Google", "Pixel 8a", 34)
                    == Edition.OTTIMIZZATA, "consiglio: Pixel 8a -> Ottimizzata");
            check(Edition.recommend(gib(12), "Google", "Pixel 8 Pro", 34)
                    == Edition.TOPPISSIMO, "consiglio: Pixel 8 Pro -> TOPPISSIMO");
            check(Edition.recommend(gib(12), "Xiaomi", "23113RKC6G", 34)
                    == Edition.TOPPISSIMO, "consiglio: modello ignoto 12GB -> TOPPISSIMO (RAM)");
            check(Edition.recommend(gib(7.5), "Acme", "X1", 33)
                    == Edition.TOPPISSIMO, "consiglio: RAM ~7,5GiB (8GB commerciali) -> TOPPISSIMO");
            check(Edition.recommend(gib(6), "Acme", "X1", 33)
                    == Edition.OTTIMIZZATA, "consiglio: modello ignoto 6GB -> Ottimizzata (RAM)");
            check(Edition.recommend(gib(4), "Acme", "X1", 30)
                    == Edition.OTTIMIZZATA, "consiglio: 4GB -> Ottimizzata");
            check(Edition.recommend(0, null, null, 0)
                    == Edition.OTTIMIZZATA, "consiglio: dati ignoti -> Ottimizzata");
            check(Edition.recommend(0, "samsung", "SM-S931B", 35)
                    == Edition.TOPPISSIMO, "consiglio: flagship noto, RAM ignota -> TOPPISSIMO");
            check(Edition.recommend(gib(6), "samsung", "SM-S901B", 33)
                    == Edition.OTTIMIZZATA, "consiglio: flagship vecchio 6GB -> Ottimizzata");
            check(Edition.recommend(gib(12), "motorola", "moto g84", 33)
                    == Edition.OTTIMIZZATA, "consiglio: Moto G 12GB -> Ottimizzata (fascia media)");
            check(Edition.recommend(gib(12), "Xiaomi", "Poco F6", 34)
                    == Edition.TOPPISSIMO, "consiglio: Poco F6 -> TOPPISSIMO");
            check(Edition.recommend(gib(12), "Xiaomi", "Poco X6", 34)
                    == Edition.OTTIMIZZATA, "consiglio: Poco X6 -> Ottimizzata");
            check(Edition.recommend(gib(12), "Acme", "X1", 28)
                    == Edition.OTTIMIZZATA, "consiglio: Android datato (SDK 28) -> Ottimizzata");
            check(Edition.recommend(gib(12), "Acme", "X1", 29)
                    == Edition.TOPPISSIMO, "consiglio: SDK 29 + 12GB -> TOPPISSIMO");

            // ---------- Release reale (opzionale, path da argomento) ----------
            if (args.length > 0) {
                String real = Files.readString(new File(args[0]).toPath(), StandardCharsets.UTF_8);
                Release rr = Release.fromJson(real);
                List<Release.Asset> ra = rr.gameApkAssets();
                check(!ra.isEmpty(), "release reale " + rr.version + ": asset Android trovato ("
                        + ra.size() + " file, " + rr.totalDownloadSize(ra) + " byte)");
                check(ra.get(0).sha256 != null, "release reale: digest SHA-256 presente");
                System.out.println("   release reale: TOPPISSIMO=" + ra.size() + " file, "
                        + "Ottimizzata presente=" + rr.hasEdition(Edition.OTTIMIZZATA));
            }
        } finally { }
        System.out.println("\nTUTTI I TEST SUPERATI (" + checks + " controlli)");
    }

    static long gib(double g) { return (long) (g * 1024 * 1024 * 1024); }

    static String asset(String name, String url, long size, String sha) {
        return "{\"name\":\"" + name + "\",\"browser_download_url\":\"" + url
                + "\",\"size\":" + size
                + (sha != null ? ",\"digest\":\"sha256:" + sha + "\"" : "") + "}";
    }

    /** Handler URL finto: serve le parti da memoria con redirect/Range/taglio. */
    static final class FakeTransport {
        static final Map<String, byte[]> FILES = new HashMap<>();
        static final Map<String, AtomicInteger> HITS = new HashMap<>();
        static final Set<String> DROP_FIRST = new HashSet<>();

        static void register(byte[][] parts) {
            for (int i = 0; i < parts.length; i++) {
                FILES.put("/Bangboo-Denny-Hunt.apk.part0" + i, parts[i]);
            }
            DROP_FIRST.add("/Bangboo-Denny-Hunt.apk.part01");
            URL.setURLStreamHandlerFactory(new URLStreamHandlerFactory() {
                @Override public URLStreamHandler createURLStreamHandler(String protocol) {
                    if (!"testhttp".equals(protocol)) return null;
                    return new URLStreamHandler() {
                        @Override protected URLConnection openConnection(URL url) {
                            return new FakeConnection(url);
                        }
                    };
                }
            });
        }

        static int hits(String path) {
            AtomicInteger h = HITS.get(path);
            return h == null ? 0 : h.get();
        }
    }

    static final class FakeConnection extends HttpURLConnection {
        private int code = -1;
        private byte[] body;
        private boolean drop;

        FakeConnection(URL url) { super(url); }

        @Override public void connect() throws IOException {
            if (code != -1) return;
            String path = url.getPath();
            FakeTransport.HITS.computeIfAbsent(path, k -> new AtomicInteger()).incrementAndGet();
            if (path.startsWith("/redir/")) {
                code = 302;
                body = new byte[0];
                return;
            }
            byte[] data = FakeTransport.FILES.get(path);
            if (data == null) { code = 404; body = new byte[0]; return; }
            drop = FakeTransport.DROP_FIRST.remove(path);
            int start = 0;
            String range = getRequestProperty("Range");
            if (range != null && range.startsWith("bytes=")) {
                start = Integer.parseInt(range.substring(6, range.indexOf('-')));
                code = 206;
            } else {
                code = 200;
            }
            body = Arrays.copyOfRange(data, start, data.length);
        }

        @Override public int getResponseCode() throws IOException { connect(); return code; }

        @Override public String getHeaderField(String name) {
            if ("Location".equalsIgnoreCase(name) && url.getPath().startsWith("/redir/")) {
                return "/" + url.getPath().substring(7);
            }
            return null;
        }

        @Override public InputStream getInputStream() throws IOException {
            connect();
            if (!drop) return new ByteArrayInputStream(body);
            final byte[] b = body;
            return new InputStream() {
                private int pos;
                @Override public int read() throws IOException {
                    byte[] one = new byte[1];
                    int n = read(one, 0, 1);
                    return n == -1 ? -1 : one[0] & 0xFF;
                }
                @Override public int read(byte[] buf, int off, int len) throws IOException {
                    if (pos >= b.length / 3) throw new IOException("Connection reset (simulato)");
                    int n = Math.min(len, b.length / 3 - pos);
                    System.arraycopy(b, pos, buf, off, n);
                    pos += n;
                    return n;
                }
            };
        }

        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
    }
}
