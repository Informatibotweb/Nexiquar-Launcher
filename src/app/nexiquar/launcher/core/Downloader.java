package app.nexiquar.launcher.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.security.MessageDigest;
import java.util.List;

/**
 * Scarica gli asset dell'edizione scelta (di norma il file singolo;
 * parti .partNN solo come fallback, ricompattate in un unico APK).
 * Ogni parte viene verificata (dimensione + SHA-256 se noto) prima di essere
 * aggiunta al file finale. Supporta ripresa con Range e tentativi multipli.
 */
public final class Downloader {
    public interface Listener {
        void onProgress(long downloadedBytes, long totalBytes, double bytesPerSecond, String currentFile);
        void onStatus(String message);
    }

    public static final class CancelledException extends IOException {
        public CancelledException() { super("Download annullato"); }
    }

    private static final int BUFFER = 64 * 1024;
    private static final int MAX_ATTEMPTS = 4;

    private volatile boolean cancelled;
    private volatile URLConnection activeConnection;

    public void cancel() {
        cancelled = true;
        URLConnection c = activeConnection;
        if (c instanceof HttpURLConnection) ((HttpURLConnection) c).disconnect();
    }

    public boolean isCancelled() { return cancelled; }

    /**
     * Scarica in destApk (ricompattando solo nel fallback in parti). Ritorna destApk.
     * I file temporanei stanno in workDir e vengono ripuliti a fine lavoro.
     */
    public File downloadAndAssemble(List<Release.Asset> assets, File workDir, File destApk,
                                    Listener listener) throws IOException {
        if (assets.isEmpty()) throw new IOException("Nessun file da scaricare nella release");
        if (!workDir.exists() && !workDir.mkdirs()) throw new IOException("Impossibile creare " + workDir);
        File parent = destApk.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        long total = 0;
        for (Release.Asset a : assets) if (a.size > 0) total += a.size;
        long doneBefore = 0;
        File assembling = new File(workDir, destApk.getName() + ".assembling");
        if (assembling.exists()) assembling.delete();

        try (OutputStream out = new FileOutputStream(assembling)) {
            for (Release.Asset asset : assets) {
                checkCancelled();
                File partFile = new File(workDir, asset.name + ".download");
                downloadAsset(asset, partFile, doneBefore, total, listener);
                if (listener != null) {
                    listener.onStatus(assets.size() > 1
                            ? "Ricompatto " + asset.name + "…"
                            : "Verifico il file scaricato…");
                }
                appendFile(partFile, out);
                partFile.delete();
                doneBefore += Math.max(asset.size, 0);
                if (listener != null) listener.onProgress(doneBefore, total, 0, asset.name);
            }
        } catch (IOException e) {
            assembling.delete();
            throw e;
        }

        long expected = total;
        if (expected > 0 && assembling.length() != expected) {
            long got = assembling.length();
            assembling.delete();
            throw new IOException("Dimensione finale errata: " + got + " byte invece di " + expected);
        }
        if (destApk.exists()) destApk.delete();
        if (!assembling.renameTo(destApk)) {
            // rename tra filesystem diversi: copia
            try (InputStream in = new FileInputStream(assembling);
                 OutputStream out = new FileOutputStream(destApk)) {
                copy(in, out);
            }
            assembling.delete();
        }
        return destApk;
    }

    private void downloadAsset(Release.Asset asset, File partFile, long doneBefore, long total,
                               Listener listener) throws IOException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            checkCancelled();
            try {
                downloadOnce(asset, partFile, doneBefore, total, listener);
                verify(asset, partFile);
                return;
            } catch (CancelledException e) {
                throw e;
            } catch (IOException e) {
                lastError = e;
                // Se il file è completo ma la verifica fallisce, riparti da zero.
                if (e.getMessage() != null && e.getMessage().startsWith("Verifica fallita")) {
                    partFile.delete();
                }
                if (attempt < MAX_ATTEMPTS) {
                    if (listener != null) {
                        listener.onStatus("Problema di rete, riprovo (" + attempt + "/" + (MAX_ATTEMPTS - 1) + ")…");
                    }
                    sleepQuietly(1500L * attempt);
                }
            }
        }
        throw lastError != null ? lastError : new IOException("Download fallito: " + asset.name);
    }

    private void downloadOnce(Release.Asset asset, File partFile, long doneBefore, long total,
                              Listener listener) throws IOException {
        long existing = partFile.exists() ? partFile.length() : 0;
        if (asset.size > 0 && existing == asset.size) return; // già completo
        if (asset.size > 0 && existing > asset.size) { partFile.delete(); existing = 0; }

        URLConnection conn = open(asset.url, existing);
        activeConnection = conn;
        try {
            int code = conn instanceof HttpURLConnection
                    ? ((HttpURLConnection) conn).getResponseCode() : HttpURLConnection.HTTP_OK;
            boolean append = false;
            if (code == HttpURLConnection.HTTP_PARTIAL) {
                append = existing > 0;
            } else if (code == HttpURLConnection.HTTP_OK) {
                append = false;
                existing = 0;
            } else {
                throw new IOException("Server ha risposto " + code + " per " + asset.name);
            }
            long downloaded = existing;
            long startTime = System.nanoTime();
            long startBytes = downloaded;
            double speed = 0;
            long lastReport = 0;
            try (InputStream in = conn.getInputStream();
                 OutputStream out = new FileOutputStream(partFile, append)) {
                byte[] buf = new byte[BUFFER];
                int n;
                while ((n = in.read(buf)) != -1) {
                    checkCancelled();
                    out.write(buf, 0, n);
                    downloaded += n;
                    long now = System.nanoTime();
                    if (listener != null && now - lastReport > 200_000_000L) {
                        double elapsed = (now - startTime) / 1e9;
                        if (elapsed > 0.2) {
                            double instant = (downloaded - startBytes) / elapsed;
                            speed = speed == 0 ? instant : speed * 0.7 + instant * 0.3;
                            startTime = now;
                            startBytes = downloaded;
                        }
                        lastReport = now;
                        listener.onProgress(doneBefore + downloaded, total, speed, asset.name);
                    }
                }
            }
            if (asset.size > 0 && downloaded != asset.size) {
                throw new IOException("Download incompleto di " + asset.name
                        + ": " + downloaded + "/" + asset.size + " byte");
            }
            if (listener != null) listener.onProgress(doneBefore + downloaded, total, speed, asset.name);
        } finally {
            activeConnection = null;
            if (conn instanceof HttpURLConnection) ((HttpURLConnection) conn).disconnect();
        }
    }

    private void verify(Release.Asset asset, File partFile) throws IOException {
        if (asset.size > 0 && partFile.length() != asset.size) {
            throw new IOException("Verifica fallita: dimensione di " + asset.name
                    + " " + partFile.length() + " invece di " + asset.size);
        }
        if (asset.sha256 != null) {
            String actual = sha256Hex(partFile);
            if (!actual.equals(asset.sha256)) {
                throw new IOException("Verifica fallita: SHA-256 di " + asset.name + " non corrisponde");
            }
        }
    }

    public static String sha256Hex(File f) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[BUFFER];
                int n;
                while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder(64);
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** GET semplice con redirect manuali (per l'API GitHub). */
    public static String httpGetString(String url) throws IOException {
        URLConnection conn = open(url, 0);
        try {
            int code = conn instanceof HttpURLConnection
                    ? ((HttpURLConnection) conn).getResponseCode() : HttpURLConnection.HTTP_OK;
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub ha risposto " + code);
            }
            try (InputStream in = conn.getInputStream()) {
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                copy(in, bos);
                return bos.toString("UTF-8");
            }
        } finally {
            if (conn instanceof HttpURLConnection) ((HttpURLConnection) conn).disconnect();
        }
    }

    private static URLConnection open(String url, long rangeStart) throws IOException {
        String current = url;
        for (int i = 0; i < 6; i++) {
            URLConnection conn = new URL(current).openConnection();
            if (conn instanceof HttpURLConnection) {
                ((HttpURLConnection) conn).setInstanceFollowRedirects(false);
            }
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Nexiquar-Launcher/1.2 (Android)");
            conn.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream, */*");
            if (rangeStart > 0) conn.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            int code = conn instanceof HttpURLConnection
                    ? ((HttpURLConnection) conn).getResponseCode() : HttpURLConnection.HTTP_OK;
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                if (conn instanceof HttpURLConnection) ((HttpURLConnection) conn).disconnect();
                if (location == null) throw new IOException("Redirect senza destinazione");
                current = new URL(new URL(current), location).toString();
                continue;
            }
            // Risposta finale: riapriamo non è necessario, ma getResponseCode è già stato
            // chiamato; il chiamante può leggere lo stream da questa connessione.
            return conn;
        }
        throw new IOException("Troppi redirect");
    }

    private void checkCancelled() throws CancelledException {
        if (cancelled) throw new CancelledException();
    }

    private static void appendFile(File src, OutputStream out) throws IOException {
        try (InputStream in = new FileInputStream(src)) {
            copy(in, out);
        }
        out.flush();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[BUFFER];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
    }

    private static void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
