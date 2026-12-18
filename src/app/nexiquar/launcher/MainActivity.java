package app.nexiquar.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.nexiquar.launcher.core.Downloader;
import app.nexiquar.launcher.core.Edition;
import app.nexiquar.launcher.core.Release;

/**
 * Nexiquar Launcher (Android): scarica Nexibot: Caccia alle Orbite da GitHub
 * (APK singolo preferito; parti .partNN solo come fallback da ricompattare),
 * lo installa e
 * lo tiene aggiornato, così il gioco può crescere in grafica e peso.
 *
 * Il gioco ha due edizioni (stesso package, stessa versione): TOPPISSIMO
 * per i flagship e Ottimizzata per i telefoni deboli/fascia media. Il
 * launcher consiglia quella adatta al telefono (RAM, modello, Android),
 * ricorda la scelta e permette di cambiarla anche dopo l'installazione
 * (salvataggi e progressi restano, perché il pacchetto è lo stesso).
 */
public class MainActivity extends Activity {
    private static final String GAME_PACKAGE = "app.bangboo.dennyhunt";
    // Repo GitHub del gioco (release v9 Nexibot-Caccia-alle-Orbite*).
    private static final String LATEST_API =
            "https://api.github.com/repos/Informatibotweb/Nexibot-Caccia-alle-Orbite/releases/latest";
    // Auto-aggiornamento del launcher stesso.
    private static final String LAUNCHER_API =
            "https://api.github.com/repos/Informatibotweb/Nexiquar-Launcher/releases/latest";
    private static final int COLOR_BG_TOP = 0xFF0B1424;
    private static final int COLOR_BG_BOTTOM = 0xFF17304A;
    private static final int COLOR_CARD = 0xE61B2B45;
    private static final int COLOR_LIME = 0xFFA6E22E;
    private static final int COLOR_LIME_DARK = 0xFF7FB81F;
    private static final int COLOR_ORANGE = 0xFFFF9F2E;
    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_MUTED = 0xFFB9C7DB;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile Downloader activeDownloader;
    private volatile boolean busy;
    private volatile boolean checking;

    private Release release;
    private Release launcherRelease;
    private Button launcherUpdateButton;
    private String installedVersion; // null se gioco non installato
    private long installedLastUpdateMs;
    private long lastCheckMs;
    private boolean checkFailed;

    private Edition recommendedEdition;
    private Edition selectedEdition;
    private Edition installedEdition;   // null se sconosciuta/non installato
    private Edition changeTargetEdition;
    private boolean editionChosenByUser;
    private long totalRamBytes;

    private TextView statusText;
    private TextView versionText;
    private TextView notesText;
    private TextView progressLabel;
    private ProgressView progressView;
    private Button primaryButton;   // Installa / Aggiorna / Riprova
    private Button playButton;      // Gioca
    private Button changeEditionButton; // Cambia edizione (dopo l'installazione)
    private Button cancelButton;
    private final LinearLayout[] editionCards = new LinearLayout[Edition.values().length];
    private final TextView[] editionSizeTexts = new TextView[Edition.values().length];
    private final TextView[] editionBadgeTexts = new TextView[Edition.values().length];
    private final TextView[] editionStateTexts = new TextView[Edition.values().length];
    private TextView editionHintText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        refreshInstalledVersion();
        initEditionState();
        buildUi();
        checkForUpdates(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Al ritorno dall'installer o dalle impostazioni aggiorna lo stato.
        refreshInstalledVersion();
        updateButtons();
        if (!busy) updateStatusText();
        if (!busy && System.currentTimeMillis() - lastCheckMs > 60_000) {
            checkForUpdates(false);
        }
    }

    @Override
    protected void onDestroy() {
        Downloader d = activeDownloader;
        if (d != null) d.cancel();
        executor.shutdownNow();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ UI
    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(22), dp(28), dp(22), dp(24));
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{COLOR_BG_TOP, COLOR_BG_BOTTOM}));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Nuovo logo originale N Nexiquar (stessa icona dell'app).
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setContentDescription("Logo Nexiquar");
        root.addView(logo, new LinearLayout.LayoutParams(dp(150), dp(150)));

        TextView title = text("NEXIQUAR", 30, COLOR_TEXT, true);
        title.setLetterSpacing(0.18f);
        root.addView(title);
        TextView subtitle = text("L A U N C H E R", 15, COLOR_LIME, true);
        subtitle.setLetterSpacing(0.35f);
        root.addView(subtitle);
        TextView game = text("Nexibot: Caccia alle Orbite", 19, COLOR_TEXT, true);
        game.setPadding(0, dp(14), 0, 0);
        root.addView(game);
        TextView tagline = text("Installa, aggiorna e gioca con un tocco.",
                14, COLOR_MUTED, false);
        tagline.setGravity(Gravity.CENTER);
        tagline.setPadding(0, dp(4), 0, dp(18));
        root.addView(tagline);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(COLOR_CARD);
        cardBg.setCornerRadius(dp(18));
        cardBg.setStroke(dp(1), 0x33A6E22E);
        card.setBackground(cardBg);
        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        versionText = text("Versione installata: controllo…", 15, COLOR_TEXT, false);
        card.addView(versionText);
        statusText = text("Cerco l'ultima versione su GitHub…", 15, COLOR_MUTED, false);
        statusText.setPadding(0, dp(6), 0, 0);
        card.addView(statusText);

        progressView = new ProgressView(this);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(16));
        pp.topMargin = dp(16);
        card.addView(progressView, pp);
        progressLabel = text("", 13, COLOR_MUTED, false);
        progressLabel.setPadding(0, dp(6), 0, 0);
        card.addView(progressLabel);

        TextView editionTitle = text("Scegli l'edizione del gioco", 16, COLOR_LIME, true);
        editionTitle.setGravity(Gravity.START);
        editionTitle.setPadding(0, dp(20), 0, dp(2));
        root.addView(editionTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView deviceText = text(deviceDescription(), 13, COLOR_MUTED, false);
        deviceText.setGravity(Gravity.START);
        deviceText.setPadding(0, 0, 0, dp(10));
        root.addView(deviceText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Ottimizzata prima, poi TOPPISSIMO (come da descrizioni).
        root.addView(buildEditionCard(Edition.OTTIMIZZATA));
        LinearLayout.LayoutParams toppParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toppParams.topMargin = dp(10);
        root.addView(buildEditionCard(Edition.TOPPISSIMO), toppParams);

        editionHintText = text("", 13, COLOR_MUTED, false);
        editionHintText.setGravity(Gravity.START);
        editionHintText.setPadding(0, dp(10), 0, 0);
        root.addView(editionHintText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        primaryButton = bigButton("Installa il gioco", COLOR_LIME, 0xFF14240A);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        bp.topMargin = dp(20);
        root.addView(primaryButton, bp);
        primaryButton.setOnClickListener(v -> onPrimaryClicked());

        playButton = bigButton("▶  Gioca", COLOR_ORANGE, 0xFF2A1700);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        plp.topMargin = dp(12);
        root.addView(playButton, plp);
        playButton.setOnClickListener(v -> launchGame());

        changeEditionButton = bigButton("⇄  Cambia edizione", 0xFF33465F, COLOR_TEXT);
        changeEditionButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        chp.topMargin = dp(12);
        root.addView(changeEditionButton, chp);
        changeEditionButton.setVisibility(View.GONE);
        changeEditionButton.setOnClickListener(v -> onChangeEditionClicked());

        cancelButton = bigButton("Annulla download", 0xFF33465F, COLOR_TEXT);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        clp.topMargin = dp(12);
        root.addView(cancelButton, clp);
        cancelButton.setVisibility(View.GONE);
        cancelButton.setOnClickListener(v -> {
            Downloader d = activeDownloader;
            if (d != null) d.cancel();
        });

        launcherUpdateButton = bigButton("⬆  Aggiorna Nexiquar Launcher", 0xFF33465F, COLOR_TEXT);
        launcherUpdateButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout.LayoutParams lup = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lup.topMargin = dp(20);
        root.addView(launcherUpdateButton, lup);
        launcherUpdateButton.setVisibility(View.GONE);
        launcherUpdateButton.setOnClickListener(v -> onLauncherUpdateClicked());

        TextView notesTitle = text("Novità dell'ultima versione Nexibot", 15, COLOR_LIME, true);
        notesTitle.setPadding(0, dp(24), 0, dp(6));
        notesTitle.setGravity(Gravity.START);
        root.addView(notesTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        notesText = text("", 13.5f, COLOR_MUTED, false);
        notesText.setGravity(Gravity.START);
        root.addView(notesText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView footer = text("Un gioco Nexiquar · nexiquar.netlify.app", 12.5f, COLOR_MUTED, false);
        footer.setPadding(0, dp(26), 0, 0);
        root.addView(footer);

        setContentView(scroll);
        refreshInstalledVersion();
        updateButtons();
    }

    /** Card selezionabile di un'edizione: descrizione, badge consigliata, dimensione. */
    private LinearLayout buildEditionCard(final Edition edition) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(13), dp(16), dp(13));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> selectEdition(edition));

        TextView badge = text("★  Consigliata per il tuo telefono", 13, COLOR_ORANGE, true);
        badge.setGravity(Gravity.START);
        card.addView(badge);
        editionBadgeTexts[edition.ordinal()] = badge;

        TextView title = text(edition.description, 15.5f, COLOR_TEXT, true);
        title.setGravity(Gravity.START);
        title.setPadding(0, dp(2), 0, 0);
        card.addView(title);

        TextView size = text("Download: controllo dimensione…", 13.5f, COLOR_MUTED, false);
        size.setGravity(Gravity.START);
        size.setPadding(0, dp(5), 0, 0);
        card.addView(size);
        editionSizeTexts[edition.ordinal()] = size;

        TextView state = text("", 13.5f, COLOR_LIME, true);
        state.setGravity(Gravity.START);
        state.setPadding(0, dp(5), 0, 0);
        card.addView(state);
        editionStateTexts[edition.ordinal()] = state;

        editionCards[edition.ordinal()] = card;
        return card;
    }

    private String deviceDescription() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        if (!maker.isEmpty()) maker = Character.toUpperCase(maker.charAt(0)) + maker.substring(1);
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        StringBuilder sb = new StringBuilder("Il tuo telefono: ");
        if (!maker.isEmpty()) sb.append(maker).append(' ');
        sb.append(model.isEmpty() ? "modello sconosciuto" : model);
        if (totalRamBytes > 0) sb.append("  ·  RAM ").append(formatBytes(totalRamBytes));
        if (Build.VERSION.RELEASE != null) sb.append("  ·  Android ").append(Build.VERSION.RELEASE);
        return sb.toString();
    }

    private TextView text(String s, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button bigButton(String label, int bg, int fg) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(fg);
        b.setAllCaps(false);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(16));
        b.setBackground(d);
        b.setStateListAnimator(null);
        return b;
    }

    // ------------------------------------------------------------- Stato
    private SharedPreferences prefs() {
        return getSharedPreferences("launcher", MODE_PRIVATE);
    }

    /** RAM totale, modello e SDK → edizione consigliata; scelta salvata o consigliata. */
    private void initEditionState() {
        totalRamBytes = readTotalRamBytes();
        recommendedEdition = Edition.recommend(totalRamBytes,
                Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT);
        Edition saved = Edition.fromId(prefs().getString("edition", null));
        editionChosenByUser = saved != null;
        // Prima apertura: preseleziona la consigliata. Se il gioco è già
        // installato ma l'edizione è sconosciuta, la scelta resta libera e
        // non blocca mai il pulsante Gioca.
        selectedEdition = saved != null ? saved : recommendedEdition;
    }

    private long readTotalRamBytes() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return 0;
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            return info.totalMem;
        } catch (Exception e) {
            return 0;
        }
    }

    private void selectEdition(Edition edition) {
        if (busy || edition == null) return;
        selectedEdition = edition;
        editionChosenByUser = true;
        prefs().edit().putString("edition", edition.id).apply();
        updateButtons();
        updateStatusText();
    }

    private void refreshInstalledVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(GAME_PACKAGE, 0);
            installedVersion = info.versionName;
            installedLastUpdateMs = info.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            installedVersion = null;
            installedLastUpdateMs = 0;
        }
        reconcileInstalledEdition();
    }

    private String ownVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    private void updateLauncherUpdateButton() {
        if (launcherUpdateButton == null) return;
        boolean launcherUpdate = launcherRelease != null
                && Release.compareVersions(launcherRelease.version, ownVersion()) > 0
                && launcherRelease.apkAsset("Nexiquar-Launcher-Android.apk") != null;
        launcherUpdateButton.setVisibility(launcherUpdate ? View.VISIBLE : View.GONE);
        if (launcherUpdate) launcherUpdateButton.setText(
                "⬆  Aggiorna Nexiquar Launcher alla " + launcherRelease.version);
        launcherUpdateButton.setEnabled(!busy);
    }

    /**
     * Capisce quale edizione è installata: le due edizioni hanno stesso
     * package e versione, quindi conta solo ciò che il launcher ha installato
     * lui stesso. Un'installazione avviata dal launcher viene confermata solo
     * se il pacchetto risulta davvero aggiornato dopo l'avvio dell'installer
     * (lastUpdateTime), così un annullamento non marca l'edizione sbagliata.
     */
    private void reconcileInstalledEdition() {
        SharedPreferences prefs = prefs();
        if (installedVersion == null) {
            installedEdition = null;
            prefs.edit().remove("installedEdition")
                    .remove("pendingInstallEdition").remove("pendingInstallVersion")
                    .remove("pendingInstallStartedMs").apply();
            return;
        }
        installedEdition = Edition.fromId(prefs.getString("installedEdition", null));
        Edition pending = Edition.fromId(prefs.getString("pendingInstallEdition", null));
        if (pending != null) {
            String pendingVersion = prefs.getString("pendingInstallVersion", null);
            long startedMs = prefs.getLong("pendingInstallStartedMs", 0);
            if (pendingVersion != null && pendingVersion.equals(installedVersion)
                    && installedLastUpdateMs >= startedMs - 5000) {
                installedEdition = pending;
                prefs.edit().putString("installedEdition", pending.id)
                        .remove("pendingInstallEdition").remove("pendingInstallVersion")
                        .remove("pendingInstallStartedMs").apply();
            } else if (startedMs > 0 && installedLastUpdateMs < startedMs - 5000
                    && System.currentTimeMillis() - startedMs > 10_000) {
                // Tornati nel launcher senza che il pacchetto sia cambiato:
                // installazione annullata, dimentica il tentativo.
                prefs.edit().remove("pendingInstallEdition")
                        .remove("pendingInstallVersion")
                        .remove("pendingInstallStartedMs").apply();
            }
        }
    }

    /** Asset dell'edizione nella release corrente, o null se assenti/incompleti. */
    private List<Release.Asset> editionAssetsOrNull(Edition edition) {
        if (release == null) return null;
        try {
            List<Release.Asset> assets = release.gameApkAssets(edition);
            return assets.isEmpty() ? null : assets;
        } catch (IllegalStateException e) {
            return null;
        }
    }

    private boolean editionIncomplete(Edition edition) {
        if (release == null) return false;
        try {
            release.gameApkAssets(edition);
            return false;
        } catch (IllegalStateException e) {
            return true;
        }
    }

    private boolean updateAvailable() {
        return release != null && installedVersion != null
                && Release.compareVersions(release.version, installedVersion) > 0;
    }

    private void updateButtons() {
        if (primaryButton == null) return;
        playButton.setVisibility(installedVersion != null ? View.VISIBLE : View.GONE);
        cancelButton.setVisibility(busy ? View.VISIBLE : View.GONE);

        // Pulsante cambia edizione: sempre disponibile dopo l'installazione.
        changeTargetEdition = null;
        if (installedVersion != null && release != null && !busy) {
            if (installedEdition == null) {
                changeTargetEdition = selectedEdition;
                changeEditionButton.setText(
                        "⇄  Reinstalla edizione scelta: " + selectedEdition.displayName);
            } else if (selectedEdition != installedEdition) {
                changeTargetEdition = selectedEdition;
                changeEditionButton.setText(
                        "⇄  Cambia edizione: installa " + selectedEdition.displayName);
            } else {
                changeTargetEdition = selectedEdition.other();
                changeEditionButton.setText(
                        "⇄  Cambia edizione: passa a " + changeTargetEdition.displayName);
            }
            changeEditionButton.setEnabled(editionAssetsOrNull(changeTargetEdition) != null);
            changeEditionButton.setVisibility(View.VISIBLE);
        } else {
            changeEditionButton.setVisibility(View.GONE);
        }

        if (busy) {
            primaryButton.setEnabled(false);
            primaryButton.setText("Download in corso…");
        } else if (release == null) {
            primaryButton.setEnabled(true);
            primaryButton.setText(checkFailed ? "↻  Riprova" : "Controllo aggiornamenti…");
        } else if (editionAssetsOrNull(selectedEdition) == null) {
            primaryButton.setEnabled(true);
            primaryButton.setText("↻  Ricontrolla aggiornamenti");
        } else if (installedVersion == null) {
            primaryButton.setEnabled(true);
            primaryButton.setText("⬇  Installa " + selectedEdition.displayName
                    + " " + release.version);
        } else if (updateAvailable()) {
            primaryButton.setEnabled(true);
            primaryButton.setText("⬇  Aggiorna alla " + release.version
                    + " (" + selectedEdition.displayName + ")");
        } else {
            primaryButton.setEnabled(true);
            primaryButton.setText("✓  Gioco aggiornato (" + installedVersion + ")");
        }
        String installed = installedVersion == null ? "non installato"
                : installedVersion + (installedEdition != null
                        ? " · " + installedEdition.displayName : " · edizione sconosciuta");
        String available = release == null ? "…" : release.version;
        versionText.setText("Installata: " + installed + "\nDisponibile: " + available);
        refreshEditionCards();
        updateLauncherUpdateButton();
    }

    /** Aggiorna badge, dimensioni, selezione e suggerimento delle card edizione. */
    private void refreshEditionCards() {
        for (Edition edition : Edition.values()) {
            int i = edition.ordinal();
            LinearLayout card = editionCards[i];
            if (card == null) continue;
            boolean selected = edition == selectedEdition;
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(selected ? 0xE6243A1C : COLOR_CARD);
            bg.setCornerRadius(dp(16));
            bg.setStroke(dp(selected ? 2 : 1), selected ? COLOR_LIME : 0x33A6E22E);
            card.setBackground(bg);
            card.setAlpha(busy ? 0.55f : 1f);
            editionBadgeTexts[i].setVisibility(
                    edition == recommendedEdition ? View.VISIBLE : View.GONE);
            if (release == null) {
                editionSizeTexts[i].setText("Download: controllo dimensione…");
            } else if (editionIncomplete(edition)) {
                editionSizeTexts[i].setText("Parti incomplete in questa release");
            } else {
                List<Release.Asset> assets = editionAssetsOrNull(edition);
                editionSizeTexts[i].setText(assets == null
                        ? "Non disponibile in questa release"
                        : "Download: " + describeDownload(assets));
            }
            String state = selected ? "●  Edizione selezionata" : "○  Tocca per selezionare";
            if (installedVersion != null && edition == installedEdition) {
                state += "  ·  installata";
            }
            editionStateTexts[i].setText(state);
            editionStateTexts[i].setTextColor(selected ? COLOR_LIME : COLOR_MUTED);
        }
        if (editionHintText != null) {
            if (installedVersion != null && installedEdition == null && !editionChosenByUser) {
                editionHintText.setText("Il gioco è già installato, ma non so quale edizione: "
                        + "scegli pure quella che preferisci, «Gioca» funziona comunque. "
                        + "La scelta varrà per aggiornamenti e reinstallazioni.");
            } else if (installedVersion != null) {
                editionHintText.setText("Cambiare edizione scarica e reinstalla l'altra: "
                        + "salvataggi e progressi restano, perché il pacchetto è lo stesso.");
            } else {
                editionHintText.setText("Puoi cambiare edizione quando vuoi, anche dopo "
                        + "l'installazione: salvataggi e progressi restano.");
            }
        }
    }

    /** Messaggio di stato coerente con edizione scelta/installata e release. */
    private void updateStatusText() {
        if (busy || release == null || statusText == null) return;
        List<Release.Asset> assets = editionAssetsOrNull(selectedEdition);
        if (assets == null) {
            String other = editionAssetsOrNull(selectedEdition.other()) != null
                    ? " Puoi scegliere l'edizione " + selectedEdition.other().displayName
                            + " qui sopra."
                    : " Riprova più tardi.";
            statusText.setText(editionIncomplete(selectedEdition)
                    ? "L'edizione " + selectedEdition.displayName + " è incompleta nella release "
                            + release.version + " (mancano delle parti)." + other
                    : "L'edizione " + selectedEdition.displayName
                            + " non è presente nella release " + release.version + "." + other);
        } else if (installedVersion == null) {
            statusText.setText("Pronto da installare: edizione " + selectedEdition.displayName
                    + ", " + describeDownload(assets) + ".");
        } else if (updateAvailable()) {
            statusText.setText("Nuova versione " + release.version + " disponibile (edizione "
                    + selectedEdition.displayName + "): " + describeDownload(assets) + ".");
        } else if (installedEdition != null && selectedEdition != installedEdition) {
            statusText.setText("Hai installata l'edizione " + installedEdition.displayName
                    + ". Tocca «Cambia edizione» per passare a " + selectedEdition.displayName
                    + ": salvataggi e progressi restano.");
        } else if (installedEdition == null && !editionChosenByUser) {
            statusText.setText("Hai già l'ultima versione. Edizione installata sconosciuta: "
                    + "scegli quella che preferisci qui sopra, «Gioca» funziona comunque.");
        } else if (installedEdition == null) {
            statusText.setText("Hai già l'ultima versione. La scelta "
                    + selectedEdition.displayName + " varrà per il prossimo aggiornamento, "
                    + "oppure reinstallala subito con il pulsante qui sotto.");
        } else {
            statusText.setText("Hai già l'ultima versione (edizione "
                    + installedEdition.displayName + "). Buona caccia alle Orbite!");
        }
    }

    private void setStatus(String s) {
        runOnUiThread(() -> statusText.setText(s));
    }

    // -------------------------------------------------------- Rete / azioni
    private void checkForUpdates(boolean manual) {
        if (busy || checking) return;
        checking = true;
        lastCheckMs = System.currentTimeMillis();
        setStatus("Cerco l'ultima versione su GitHub…");
        executor.execute(() -> {
            try {
                String json = Downloader.httpGetString(LATEST_API);
                Release r = Release.fromJson(json);
                try { launcherRelease = Release.fromJson(Downloader.httpGetString(LAUNCHER_API)); }
                catch (Exception ignored) { }
                runOnUiThread(() -> {
                    checking = false;
                    checkFailed = false;
                    release = r;
                    refreshInstalledVersion();
                    notesText.setText(r.notes.trim());
                    updateButtons();
                    updateStatusText();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    checking = false;
                    checkFailed = true;
                    lastCheckMs = 0;
                    statusText.setText("Non riesco a contattare GitHub: " + friendlyError(e)
                            + "\nControlla la connessione e tocca di nuovo il pulsante.");
                    updateButtons();
                });
            }
        });
    }

    private String describeDownload(List<Release.Asset> assets) {
        long total = release.totalDownloadSize(assets);
        String size = total > 0 ? formatBytes(total) : "dimensione ignota";
        return assets.size() > 1
                ? "download " + size + " in " + assets.size() + " parti (fallback: le ricompatto io)"
                : "download " + size;
    }

    private void onPrimaryClicked() {
        if (busy) return;
        if (release == null) { checkForUpdates(true); return; }
        if (editionAssetsOrNull(selectedEdition) == null) {
            // Edizione scelta assente/incompleta: lo stato spiega e suggerisce
            // l'altra; il pulsante ricontrolla la release.
            updateStatusText();
            checkForUpdates(true);
            return;
        }
        if (installedVersion != null && !updateAvailable()) {
            checkForUpdates(true);
            return;
        }
        startDownloadAndInstall(selectedEdition);
    }

    /** Cambia edizione dopo l'installazione: scarica e reinstalla l'altra. */
    private void onChangeEditionClicked() {
        if (busy || release == null || installedVersion == null) return;
        Edition target = changeTargetEdition;
        if (target == null) return;
        if (editionAssetsOrNull(target) == null) {
            setStatus("L'edizione " + target.displayName + " non è disponibile nella release "
                    + release.version + ". Resta installata l'edizione attuale.");
            return;
        }
        if (target != selectedEdition) {
            selectedEdition = target;
            editionChosenByUser = true;
            prefs().edit().putString("edition", target.id).apply();
        }
        startDownloadAndInstall(target);
    }

    private File updatesDir() {
        return new File(getCacheDir(), "updates");
    }

    /** APK scaricato dell'edizione (nome asset esatto, esposto dal FileProvider). */
    private File destApk(Edition edition) {
        return new File(updatesDir(), edition.apkName);
    }

    private void startDownloadAndInstall(final Edition edition) {
        final Release r = release;
        final List<Release.Asset> assets;
        try {
            assets = r.gameApkAssets(edition);
        } catch (IllegalStateException e) {
            setStatus(e.getMessage() + ". Prova l'edizione "
                    + edition.other().displayName + ".");
            return;
        }
        if (assets.isEmpty()) {
            setStatus("L'edizione " + edition.displayName + " non è presente nella release "
                    + r.version + ". Prova l'edizione " + edition.other().displayName + ".");
            return;
        }
        // Se l'APK di questa versione ed edizione è già scaricato e verificato,
        // installa subito. (downloadedEdition assente = cache del launcher 1.0,
        // che scaricava solo l'edizione TOPPISSIMO.)
        SharedPreferences prefs = prefs();
        String downloadedEdition = prefs.getString("downloadedEdition", null);
        boolean cachedEdition = edition.id.equals(downloadedEdition)
                || (downloadedEdition == null && edition == Edition.TOPPISSIMO);
        if (destApk(edition).exists() && cachedEdition
                && r.version.equals(prefs.getString("downloadedVersion", null))) {
            installDownloadedApk(edition);
            return;
        }
        long total = r.totalDownloadSize(assets);
        if (total > 0 && !hasFreeSpace(total * 2 + 20L * 1024 * 1024)) {
            setStatus("Spazio libero insufficiente: servono circa "
                    + formatBytes(total * 2) + (assets.size() > 1
                            ? " liberi per scaricare e ricompattare le parti."
                            : " liberi per scaricare e installare il file unico."));
            return;
        }
        busy = true;
        updateButtons();
        progressView.setProgress(0);
        setStatus("Scarico Nexibot: Caccia alle Orbite " + r.version + " (edizione "
                + edition.displayName + ")…");
        executor.execute(() -> {
            Downloader downloader = new Downloader();
            activeDownloader = downloader;
            try {
                File apk = downloader.downloadAndAssemble(assets, updatesDir(), destApk(edition),
                        new Downloader.Listener() {
                            @Override
                            public void onProgress(long done, long tot, double speed, String file) {
                                runOnUiThread(() -> {
                                    if (tot > 0) progressView.setProgress((float) done / tot);
                                    String pct = tot > 0
                                            ? String.format(Locale.ITALIAN, "%.0f%%", 100.0 * done / tot)
                                            : "";
                                    progressLabel.setText(pct + "  ·  " + formatBytes(done)
                                            + (tot > 0 ? " / " + formatBytes(tot) : "")
                                            + (speed > 0 ? "  ·  " + formatBytes((long) speed) + "/s" : ""));
                                });
                            }
                            @Override public void onStatus(String message) { setStatus(message); }
                        });
                String problem = verifyApkPackage(apk, r.version);
                if (problem != null) throw new java.io.IOException(problem);
                prefs.edit().putString("downloadedVersion", r.version)
                        .putString("downloadedEdition", edition.id).apply();
                runOnUiThread(() -> {
                    busy = false;
                    progressView.setProgress(1f);
                    progressLabel.setText("Download completato e verificato ✓");
                    setStatus("Pronto! Apro l'installer di Android…");
                    updateButtons();
                    installDownloadedApk(edition);
                });
            } catch (Downloader.CancelledException e) {
                runOnUiThread(() -> {
                    busy = false;
                    setStatus("Download annullato. Puoi riprendere quando vuoi: "
                            + "il download già fatto non si perde.");
                    progressLabel.setText("");
                    updateButtons();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    setStatus("Qualcosa è andato storto: " + friendlyError(e)
                            + "\nTocca il pulsante per riprovare.");
                    updateButtons();
                });
            } finally {
                activeDownloader = null;
            }
        });
    }

    private boolean hasFreeSpace(long needed) {
        try {
            StatFs fs = new StatFs(getCacheDir().getAbsolutePath());
            return fs.getAvailableBytes() >= needed;
        } catch (Exception e) {
            return true;
        }
    }

    /** Controlla che l'APK scaricato sia davvero il gioco e della versione attesa. */
    private String verifyApkPackage(File apk, String expectedVersion) {
        PackageInfo info = getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
        if (info == null) return "Il file scaricato non è un APK valido.";
        if (!GAME_PACKAGE.equals(info.packageName)) {
            return "Il pacchetto scaricato non è Nexibot: Caccia alle Orbite (" + info.packageName + ").";
        }
        if (info.versionName != null
                && Release.compareVersions(info.versionName, expectedVersion) != 0) {
            return "Versione scaricata " + info.versionName + " diversa da " + expectedVersion + ".";
        }
        return null;
    }

    private void installDownloadedApk(Edition edition) {
        File apk = destApk(edition);
        if (!apk.exists()) {
            setStatus("File di installazione non trovato: riprova il download.");
            prefs().edit().remove("downloadedVersion").remove("downloadedEdition").apply();
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("Un permesso e via")
                    .setMessage("Per installare il gioco, Android chiede di consentire "
                            + "l'installazione da Nexiquar Launcher.\n\n"
                            + "Tocca «Apri impostazioni», attiva «Consenti da questa sorgente», "
                            + "poi torna qui e tocca di nuovo il pulsante: il download è già fatto.")
                    .setPositiveButton("Apri impostazioni", (d, w) -> {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    })
                    .setNegativeButton("Annulla", null)
                    .show();
            return;
        }
        // Ricorda cosa stiamo installando: al ritorno, refreshInstalledVersion
        // conferma l'edizione installata solo se il pacchetto è cambiato davvero.
        if (release != null) {
            prefs().edit().putString("pendingInstallEdition", edition.id)
                    .putString("pendingInstallVersion", release.version)
                    .putLong("pendingInstallStartedMs", System.currentTimeMillis())
                    .apply();
        }
        Uri uri = new Uri.Builder()
                .scheme("content")
                .authority(getPackageName() + ".files")
                .appendPath(apk.getName())
                .build();
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            setStatus("Non riesco ad aprire l'installer: " + friendlyError(e));
        }
    }

    private void onLauncherUpdateClicked() {
        if (busy || launcherRelease == null) return;
        Release.Asset a = launcherRelease.apkAsset("Nexiquar-Launcher-Android.apk");
        if (a == null) return;
        downloadAndInstallGeneric(launcherRelease, a, "Nexiquar-Launcher-Android.apk",
                getPackageName(), "Nexiquar Launcher");
    }

    /** Download+verifica+installazione generica (auto-update launcher). */
    private void downloadAndInstallGeneric(final Release r, final Release.Asset asset,
            final String destName, final String expectedPackage, final String label) {
        busy = true;
        updateButtons();
        progressView.setProgress(0);
        setStatus("Scarico " + label + " " + r.version + "…");
        executor.execute(() -> {
            Downloader downloader = new Downloader();
            activeDownloader = downloader;
            try {
                File dest = new File(updatesDir(), destName);
                File apk = downloader.downloadAndAssemble(
                        java.util.Collections.singletonList(asset), updatesDir(), dest,
                        new Downloader.Listener() {
                            @Override public void onProgress(long done, long tot, double speed, String file) {
                                runOnUiThread(() -> {
                                    if (tot > 0) progressView.setProgress((float) done / tot);
                                    progressLabel.setText(formatBytes(done)
                                            + (tot > 0 ? " / " + formatBytes(tot) : ""));
                                });
                            }
                            @Override public void onStatus(String m) { setStatus(m); }
                        });
                PackageInfo info = getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
                if (info == null || !expectedPackage.equals(info.packageName)) {
                    throw new java.io.IOException("Pacchetto scaricato non valido per " + label);
                }
                if (info.versionName != null
                        && Release.compareVersions(info.versionName, r.version) != 0) {
                    throw new java.io.IOException("Versione scaricata " + info.versionName
                            + " diversa da " + r.version);
                }
                runOnUiThread(() -> {
                    busy = false;
                    progressView.setProgress(1f);
                    progressLabel.setText("Download completato e verificato ✓");
                    updateButtons();
                    installApkFile(apk, label);
                });
            } catch (Downloader.CancelledException e) {
                runOnUiThread(() -> { busy = false; setStatus("Download annullato."); updateButtons(); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    setStatus("Qualcosa è andato storto con " + label + ": " + friendlyError(e));
                    updateButtons();
                });
            } finally { activeDownloader = null; }
        });
    }

    private void installApkFile(File apk, String label) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("Un permesso e via")
                    .setMessage("Per installare " + label + ", consenti l'installazione da "
                            + "Nexiquar Launcher nelle impostazioni, poi riprova: il download è già fatto.")
                    .setPositiveButton("Apri impostazioni", (d, w) -> startActivity(
                            new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("Annulla", null).show();
            return;
        }
        Uri uri = new Uri.Builder().scheme("content")
                .authority(getPackageName() + ".files").appendPath(apk.getName()).build();
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(intent); }
        catch (Exception e) { setStatus("Non riesco ad aprire l'installer: " + friendlyError(e)); }
    }

    private void launchGame() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(GAME_PACKAGE);
        if (intent == null) {
            Toast.makeText(this, "Gioco non ancora installato", Toast.LENGTH_SHORT).show();
            refreshInstalledVersion();
            updateButtons();
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private String friendlyError(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) m = e.getClass().getSimpleName();
        return m;
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB"};
        double v = bytes;
        int u = -1;
        while (v >= 1024 && u < units.length - 1) { v /= 1024; u++; }
        return String.format(Locale.ITALIAN, v >= 100 ? "%.0f %s" : "%.1f %s", v, units[u]);
    }

    // ------------------------------------------------------------ Viste custom
    /** Barra di avanzamento arrotondata lime su traccia scura. */
    static final class ProgressView extends View {
        private float progress;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ProgressView(android.content.Context ctx) { super(ctx); }

        void setProgress(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float h = getHeight();
            float r = h / 2f;
            paint.setColor(0xFF0E1C30);
            canvas.drawRoundRect(new RectF(0, 0, getWidth(), h), r, r, paint);
            if (progress > 0) {
                paint.setShader(new LinearGradient(0, 0, getWidth(), 0,
                        COLOR_LIME_DARK, COLOR_LIME, Shader.TileMode.CLAMP));
                float w = Math.max(h, getWidth() * progress);
                canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, paint);
                paint.setShader(null);
            }
        }
    }
}
